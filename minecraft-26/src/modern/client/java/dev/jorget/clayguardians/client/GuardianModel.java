package dev.jorget.clayguardians.client;

import dev.jorget.clayguardians.Guardian;
import dev.jorget.clayguardians.client.GuardianMotion.Clip;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.util.Mth;

/** Model from the supplied Clay_Guardians Blockbench archive. */
final class GuardianModel extends EntityModel<GuardianRenderer.State> {
    private final ModelPart[] rig;
    private final GuardianMotion motion = new GuardianMotion();

    GuardianModel(ModelPart root) {
        super(root);
        var pivot = root.getChild("root");
        var body = pivot.getChild("body");
        rig = new ModelPart[] {pivot, body, body.getChild("head"), body.getChild("right_arm"),
                body.getChild("left_arm"), pivot.getChild("right_leg"), pivot.getChild("left_leg")};
    }

    static LayerDefinition layer() {
        var mesh = new MeshDefinition();
        var root = mesh.getRoot().addOrReplaceChild("root", CubeListBuilder.create(), PartPose.offset(0f,24f,0f));
        var body = root.addOrReplaceChild("body", CubeListBuilder.create()
                .texOffs(0,16).addBox(-5f,-7f,-3f,10f,6f,6f)
                .texOffs(37,0).addBox(-4f,-1f,-2f,8f,2f,5f)
                , PartPose.offset(0f,-5f,0f));
        body.addOrReplaceChild("head", CubeListBuilder.create()
                .texOffs(0,0).addBox(-5f,-7f,-4f,10f,7f,8f)
                .texOffs(37,8).addBox(-1f,-4f,-6f,2f,3f,2f)
                .texOffs(37,14).addBox(-4f,-5f,-5f,8f,1f,1f)
                .texOffs(38,17).addBox(-3f,-8f,-2f,6f,1f,4f)
                .texOffs(38,23).addBox(-4f,-9f,-3f,8f,1f,1f)
                .texOffs(38,26).addBox(-4f,-9f,2f,8f,1f,1f)
                .texOffs(38,29).addBox(-4f,-9f,-2f,1f,1f,4f)
                .texOffs(49,29).addBox(3f,-9f,-2f,1f,1f,4f)
                , PartPose.offset(0f,-7f,-1f));
        body.addOrReplaceChild("right_arm", CubeListBuilder.create()
                .texOffs(0,39).addBox(-2f,-1f,-2f,4f,6f,5f)
                .texOffs(0,51).addBox(-3f,5f,-3f,5f,4f,6f)
                , PartPose.offset(-7f,-6f,0f));
        body.addOrReplaceChild("left_arm", CubeListBuilder.create()
                .texOffs(19,39).addBox(-2f,-1f,-2f,4f,6f,5f)
                .texOffs(23,51).addBox(-2f,5f,-3f,5f,4f,6f)
                , PartPose.offset(7f,-6f,0f));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create()
                .texOffs(0,29).addBox(-2f,0f,-3f,4f,4f,5f)
                , PartPose.offset(-2.5f,-4f,0f));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create()
                .texOffs(19,29).addBox(-2f,0f,-3f,4f,4f,5f)
                , PartPose.offset(2.5f,-4f,0f));
        return LayerDefinition.create(mesh, 64, 64);
    }

    private static float smooth(float f) {
        f = Math.clamp(f, 0, 1);
        return f*f*(3-2*f);
    }

    @Override public void setupAnim(GuardianRenderer.State state) {
        super.setupAnim(state);
        if (state.deathTime > 0) {
            motion.apply(rig, Clip.DEATH, state.deathTime * .05f, false, 1f);
            return;
        }

        Clip action = switch (state.motion) {
            case NONE -> state.wetAge >= 0 ? Clip.SOFTEN : null;
            case ACTIVATE -> Clip.ACTIVATE;
            case ATTACK_RIGHT -> Clip.ATTACK_RIGHT;
            case ATTACK_LEFT -> Clip.ATTACK_LEFT;
            case SLAM -> Clip.SLAM;
            case HURT -> Clip.HURT;
            case REPAIR, REPAIR_CRACKED -> Clip.REPAIR;
        };
        float actionSeconds = (action == Clip.SOFTEN ? state.wetAge : state.motionAge) * .05f;
        float actionWeight = 0f;
        if (action == Clip.SOFTEN) actionWeight = smooth(actionSeconds / .12f);
        else if (action != null) {
            actionWeight = Math.min(smooth((actionSeconds + .035f) / .09f),
                                    smooth((action.duration() - actionSeconds) / .10f));
        }

        float walking = smooth((state.walkAnimationSpeed - .018f) / .105f);
        float running = state.running ? smooth((state.walkAnimationSpeed - .07f) / .15f) : 0f;
        float base = 1 - actionWeight;
        motion.apply(rig, state.fired ? Clip.GUARD : Clip.IDLE, state.ageInTicks * .05f, true, base * (1 - walking));
        motion.apply(rig, Clip.WALK, state.walkAnimationPos * .135f, true, base * walking * (1 - running));
        motion.apply(rig, Clip.RUN, state.walkAnimationPos * .11f, true, base * walking * running);
        if (action != null) motion.apply(rig, action, actionSeconds, false, actionWeight);

        // Keep a subtle amount of natural tracking underneath the supplied idles.
        if (state.motion == Guardian.Motion.NONE && action != Clip.SOFTEN) {
            rig[2].yRot += Math.clamp(state.yRot,-18,18) * Mth.DEG_TO_RAD * .18f;
            rig[2].xRot += Math.clamp(state.xRot,-20,20) * Mth.DEG_TO_RAD * .13f;
        }
    }
}
