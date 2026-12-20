package dev.jorget.clayguardians.client;

import dev.jorget.clayguardians.ClayGuardians;
import dev.jorget.clayguardians.Guardian;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;

final class GuardianRenderer extends MobRenderer<Guardian, GuardianRenderer.State, GuardianModel> {
    private static final Identifier RAW = texture("raw");
    private static final Identifier FIRED = texture("fired");
    private static final Identifier CRACKED = texture("cracked");
    private static final Identifier RAW_CRACKED = texture("raw_cracked");

    static final class State extends LivingEntityRenderState {
        boolean fired;
        boolean running;
        boolean cracked;
        Guardian.Motion motion;
        float motionAge;
        float wetAge;
    }

    private static Identifier texture(String state) {
        return ClayGuardians.id("textures/entity/guardian_" + state + ".png");
    }

    GuardianRenderer(EntityRendererProvider.Context context) {
        super(context, new GuardianModel(context.bakeLayer(ClayGuardiansClient.LAYER)), 0.36f);
    }

    @Override protected float getFlipDegrees() { return 0f; }

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(Guardian guardian, State state, float partialTick) {
        super.extractRenderState(guardian, state, partialTick);
        state.fired = guardian.fired();
        state.running = guardian.isAggressive();
        state.motion = guardian.currentMotion(partialTick);
        state.motionAge = guardian.currentMotionAge(partialTick);
        state.wetAge = guardian.wetMotionAge(partialTick);
        state.cracked = guardian.cracked() || state.motion == Guardian.Motion.REPAIR_CRACKED && state.motionAge < 17f;
    }

    @Override public Identifier getTextureLocation(State state) {
        return state.fired ? (state.cracked ? CRACKED : FIRED) : (state.cracked ? RAW_CRACKED : RAW);
    }
}
