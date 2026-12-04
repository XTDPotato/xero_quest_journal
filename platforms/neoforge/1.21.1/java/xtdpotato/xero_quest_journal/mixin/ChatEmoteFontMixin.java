package xtdpotato.xero_quest_journal.mixin;

import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.SheetGlyphInfo;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import xtdpotato.xero_quest_journal.client.ClientChatEmotes;

@Mixin(FontSet.class)
abstract class ChatEmoteFontMixin {
    @Shadow public abstract ResourceLocation name();

    @Shadow private BakedGlyph stitch(SheetGlyphInfo glyph) { throw new AssertionError(); }

    @Inject(method = "getGlyphInfo", at = @At("HEAD"), cancellable = true)
    private void journalChatGlyphInfo(int codePoint, boolean filter, CallbackInfoReturnable<GlyphInfo> result) {
        if (!name().equals(Minecraft.DEFAULT_FONT)) return;
        var glyph = ClientChatEmotes.dynamicGlyph(codePoint);
        if (glyph != null) result.setReturnValue(glyph);
    }

    @Inject(method = "computeBakedGlyph", at = @At("HEAD"), cancellable = true)
    private void journalChatBakeGlyph(int codePoint, CallbackInfoReturnable<BakedGlyph> result) {
        if (!name().equals(Minecraft.DEFAULT_FONT)) return;
        var glyph = ClientChatEmotes.dynamicGlyph(codePoint);
        if (glyph != null) result.setReturnValue(glyph.bake(this::stitch));
    }
}
