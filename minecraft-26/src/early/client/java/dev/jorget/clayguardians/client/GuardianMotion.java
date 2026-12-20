package dev.jorget.clayguardians.client;

import java.io.DataInputStream;
import java.io.IOException;
import java.util.Objects;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;

final class GuardianMotion {
    enum Clip {
        IDLE, GUARD, WALK, RUN, ATTACK_RIGHT, ATTACK_LEFT, SLAM, HURT, ACTIVATE, REPAIR, SOFTEN, DEATH;
        float duration() { return CLIPS[ordinal()].duration; }
    }

    private record Channel(int part, boolean quaternion, float[][] samples) {}
    private record Animation(float duration, Channel[] channels) {}
    private static final Animation[] CLIPS = load();

    private static Animation[] load() {
        try (var in = new DataInputStream(Objects.requireNonNull(GuardianMotion.class.getResourceAsStream(
                "/assets/clayguardians/animations/guardian_motion.bin")))) {
            if (in.readInt() != 0x434c4159 || in.readUnsignedByte() != 1) throw new IOException("unexpected clip format");
            var list = new Animation[in.readUnsignedByte()];
            if (list.length != Clip.values().length) throw new IOException("unexpected clip count");
            for (int i = 0; i < list.length; i++) {
                float duration = in.readFloat();
                var channels = new Channel[in.readUnsignedByte()];
                for (int j = 0; j < channels.length; j++) {
                    int part = in.readUnsignedByte();
                    boolean rotating = in.readUnsignedByte() == 1;
                    var keys = new float[in.readUnsignedByte()][rotating ? 5 : 4];
                    for (var key : keys) for (int k = 0; k < key.length; k++) key[k] = in.readFloat();
                    channels[j] = new Channel(part, rotating, keys);
                }
                list[i] = new Animation(duration, channels);
            }
            if (in.read() != -1) throw new IOException("extra data after animation tracks");
            return list;
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private final Quaternionf q1 = new Quaternionf(), q2 = new Quaternionf(), blend = new Quaternionf();

    void apply(ModelPart[] rig, Clip clip, float seconds, boolean looping, float weight) {
        if (weight <= 0.0001f) return;
        var animation = CLIPS[clip.ordinal()];
        float time = looping ? seconds % animation.duration : Math.clamp(seconds, 0, animation.duration);
        for (Channel channel : animation.channels) {
            var samples = channel.samples;
            int hi = 1;
            while (hi < samples.length && samples[hi][0] < time) hi++;
            var b = samples[Math.min(hi, samples.length - 1)];
            var a = samples[Math.min(hi - 1, samples.length - 1)];
            float f = a == b ? 0f : Math.clamp((time - a[0]) / (b[0] - a[0]), 0f, 1f);
            var part = rig[channel.part];
            if (channel.quaternion) {
                q1.set(a[1], a[2], a[3], a[4]).slerp(q2.set(b[1], b[2], b[3], b[4]), f);
                part.rotateBy(blend.identity().slerp(q1, weight));
            } else {
                part.x += Mth.lerp(f, a[1], b[1]) * weight;
                part.y += Mth.lerp(f, a[2], b[2]) * weight;
                part.z += Mth.lerp(f, a[3], b[3]) * weight;
            }
        }
    }
}
