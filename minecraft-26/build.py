#!/usr/bin/env python3
"""Build a single Clay Golems source variant with the official unobfuscated 26.x APIs."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess
import tempfile
from urllib.parse import quote
from urllib.request import urlopen
import zipfile

ROOT = Path(__file__).parent.resolve()
TARGETS = {
    "26.1.x": ("26.1.2", ["26.1", "26.1.1", "26.1.2"], "0.155.5+26.1.2", "26.1", True),
    "26.2": ("26.2", "26.2", "0.161.2+26.2", "26.2", True),
    "26.3": ("26.3", "26.3", "0.170.0+26.3", "early", False),
    "26.4.x": ("26.4", ["26.4", "26.4.1"], "0.170.0+26.4.1", "modern", False),
}
MAVEN = "https://maven.fabricmc.net"

def digest(path, algorithm):
    with path.open("rb") as file:
        return hashlib.file_digest(file, algorithm).hexdigest()

def fetch(url, dest, expected=None, algorithm="sha1"):
    if dest.is_file() and (expected is None or digest(dest, algorithm) == expected):
        return dest
    import shutil
    dest.parent.mkdir(parents=True, exist_ok=True)
    temporary = dest.with_suffix(dest.suffix + ".tmp")
    with urlopen(url, timeout=90) as response, temporary.open("wb") as file:
        shutil.copyfileobj(response, file)
    if expected is not None and digest(temporary, algorithm) != expected:
        temporary.unlink()
        raise ValueError(f"Bad checksum for {dest.name}")
    temporary.replace(dest)
    return dest

def extract_jars(outer, folder):
    paths = []
    with zipfile.ZipFile(outer) as archive:
        for name in archive.namelist():
            if name.startswith(("META-INF/jars/", "META-INF/libraries/", "META-INF/versions/")) and name.endswith(".jar"):
                dest = folder / Path(name).name
                dest.write_bytes(archive.read(name))
                paths.append(dest)
    return paths

def build(target, cache, out, java):
    game, versions, api, variant, old_recipe = TARGETS[target]
    manifest = json.loads(fetch("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json",
                                cache / "version_manifest_v2.json").read_text())
    version = next(entry for entry in manifest["versions"] if entry["id"] == game)
    metadata = json.loads(fetch(version["url"], cache / f"{game}.json", version["sha1"]).read_text())
    game_jars = {}
    for kind in ("server", "client"):
        entry = metadata["downloads"][kind]
        game_jars[kind] = fetch(entry["url"], cache / f"{game}-{kind}.jar", entry["sha1"])
    fabric_artifact = cache / f"fabric-api-{game}.jar"
    api_base = f"{MAVEN}/net/fabricmc/fabric-api/fabric-api/{quote(api)}/fabric-api-{quote(api)}.jar"
    if not fabric_artifact.exists():
        sha = fetch(api_base + ".sha1", cache / f"fabric-api-{game}.sha1").read_text().split()[0]
        fetch(api_base, fabric_artifact, sha)
    loader_jars = []
    for name, version in (("fabric-loader", "0.20.1"), ("sponge-mixin", "0.17.5+mixin.0.8.7")):
        filename = f"{name}-{version}.jar"
        url = f"{MAVEN}/net/fabricmc/{name}/{quote(version)}/{quote(filename)}"
        loader_jars.append(fetch(url, cache / filename))
    with tempfile.TemporaryDirectory(prefix="clay-build-") as directory:
        root = Path(directory)
        classes = root / "classes"; classes.mkdir()
        libraries = root / "libraries"; libraries.mkdir()
        dependencies = [game_jars["client"], *extract_jars(game_jars["server"], libraries),
                        *extract_jars(fabric_artifact, libraries), *loader_jars]
        src = ROOT / "src" / variant
        files = sorted(src.glob("main/java/**/*.java")) + sorted(src.glob("client/java/**/*.java"))
        subprocess.run([java, "--release", "25", "-proc:none", "-encoding", "UTF-8", "-classpath",
                        os.pathsep.join(map(str, dependencies)), "-d", str(classes), *map(str, files)], check=True)
        version = f"1.0.0+mc{target}"
        output = out / f"Clay-Golems-{version}.jar"
        resources = ROOT / "src" / "modern" / "main" / "resources"
        with zipfile.ZipFile(output, "w", zipfile.ZIP_DEFLATED) as jar:
            for file in sorted(resources.rglob("*")):
                if not file.is_file():
                    continue
                path = file.relative_to(resources).as_posix()
                data = file.read_bytes()
                if path == "fabric.mod.json":
                    config = json.loads(data)
                    config["version"] = version
                    config["depends"]["minecraft"] = versions
                    config["depends"]["fabric-api"] = ">=" + api
                    data = (json.dumps(config, indent=2) + "\n").encode()
                if old_recipe and path == "data/clayguardians/advancement/recipes/fired_guardian.json":
                    data = data.replace(b'"recipes": "clayguardians:fired_guardian"',
                                        b'"recipe": "clayguardians:fired_guardian"')
                jar.writestr(path, data)
            for file in sorted(classes.rglob("*.class")):
                jar.write(file, file.relative_to(classes).as_posix())
        with zipfile.ZipFile(output) as jar:
            assert jar.testzip() is None
        print(output)

if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--target", choices=TARGETS)
    parser.add_argument("--java-home", type=Path, help="JDK 25; defaults to JAVA_HOME or javac on PATH")
    parser.add_argument("--cache", type=Path, default=ROOT / ".build-cache")
    parser.add_argument("--out", type=Path, default=ROOT / "build")
    opts = parser.parse_args()
    opts.out.mkdir(parents=True, exist_ok=True)
    home = opts.java_home or os.environ.get("JAVA_HOME")
    executable = "javac.exe" if os.name == "nt" else "javac"
    javac = str(Path(home) / "bin" / executable) if home else executable
    for target in ([opts.target] if opts.target else list(TARGETS)):
        build(target, opts.cache, opts.out, javac)
