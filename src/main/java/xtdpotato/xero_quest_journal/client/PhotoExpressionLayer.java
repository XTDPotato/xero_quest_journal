package xtdpotato.xero_quest_journal.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

final class PhotoExpressionLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");

    PhotoExpressionLayer(PlayerRenderer parent) { super(parent); }

    @Override public void render(PoseStack pose, MultiBufferSource buffer, int light, AbstractClientPlayer player,
                                 float swing, float amount, float partialTick, float age, float yaw, float pitch) {
        int expression = AdventureCameraScreen.expressionFor(player);
        if (expression == 0 || player.isInvisible() || !getParentModel().head.visible) return;
        pose.pushPose();
        getParentModel().head.translateAndRotate(pose);
        var output = buffer.getBuffer(RenderType.entityCutoutNoCull(WHITE));
        int dark = 0xFF3C2F3C;
        int bright = 0xFFFDF1E8;
        if (expression == 1) {
            pixel(output, pose.last(), -3, -3, 2, 1, dark, light);
            pixel(output, pose.last(), 1, -3, 2, 1, bright, light);
            pixel(output, pose.last(), 2, -3, 1, 1, dark, light);
            pixel(output, pose.last(), -1, -1, 2, .5F, dark, light);
        } else {
            pixel(output, pose.last(), -3, -4, 2, .5F, dark, light);
            pixel(output, pose.last(), 1, -4, 2, .5F, dark, light);
            pixel(output, pose.last(), 0, -1.2F, 2, .5F, dark, light);
        }
        pose.popPose();
    }

    private static void pixel(com.mojang.blaze3d.vertex.VertexConsumer consumer, PoseStack.Pose pose,
                              float x, float y, float width, float height, int color, int light) {
        vertex(consumer, pose, x, y, color, light);
        vertex(consumer, pose, x, y + height, color, light);
        vertex(consumer, pose, x + width, y + height, color, light);
        vertex(consumer, pose, x + width, y, color, light);
    }

    private static void vertex(com.mojang.blaze3d.vertex.VertexConsumer consumer, PoseStack.Pose pose,
                               float x, float y, int color, int light) {
        consumer.addVertex(pose.pose(), x / 16F, y / 16F, -4.55F / 16F).setColor(color).setUv(.5F, .5F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, 0, -1);
    }
}
