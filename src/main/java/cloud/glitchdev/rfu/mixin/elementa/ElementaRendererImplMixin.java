package cloud.glitchdev.rfu.mixin.elementa;

import cloud.glitchdev.rfu.config.categories.OtherSettings;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import gg.essential.elementa.renderer.SpecialRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import java.util.ArrayList;
import java.util.List;

@SuppressWarnings("KotlinInternalInJava")
@Mixin(targets = "gg.essential.elementa.renderer.impl.ElementaRendererImpl", remap = false)
public class ElementaRendererImplMixin {
    @Unique
    private static final int RFU$FONT_ATLAS_PADDING = 8;

    @WrapOperation(
        method = "bakeSpecialElements(Ljava/util/List;Lgg/essential/elementa/renderer/SpecialRenderer$Factory;Ljava/util/List;)V",
        at = @At(
            value = "INVOKE",
            target = "Lgg/essential/elementa/renderer/impl/PackingKt;packMany$default(Ljava/util/List;IIILjava/lang/Object;)Ljava/util/List;",
            ordinal = 1
        )
    )
    private List<gg.essential.elementa.renderer.impl.Packing> rfu$padFontAtlas(
        List<gg.essential.elementa.renderer.impl.PackTexture> textures,
        int maxAtlasSize,
        int discardStep,
        int mask,
        Object obj,
        Operation<List<gg.essential.elementa.renderer.impl.Packing>> original,
        @Local(name = "renderer") SpecialRenderer<?> renderer
    ) {
        if (!OtherSettings.INSTANCE.getPatchElementaTextBleed()
            || textures.size() <= 1
            || !renderer.getClass().getName().equals("gg.essential.elementa.FontSpecialRenderer")) {
            return original.call(textures, maxAtlasSize, discardStep, mask, obj);
        }

        int count = textures.size();
        List<gg.essential.elementa.renderer.impl.PackTexture> padded = new ArrayList<>(count);
        int[] padXs = new int[count];
        int[] padYs = new int[count];

        for (gg.essential.elementa.renderer.impl.PackTexture tex : textures) {
            int id = tex.getId();
            int extraW = Math.clamp((long) maxAtlasSize - tex.getW(), 0, RFU$FONT_ATLAS_PADDING * 2);
            int extraH = Math.clamp((long) maxAtlasSize - tex.getH(), 0, RFU$FONT_ATLAS_PADDING * 2);
            if (id >= 0 && id < count) {
                padXs[id] = extraW / 2;
                padYs[id] = extraH / 2;
            }
            padded.add(new gg.essential.elementa.renderer.impl.PackTexture(id, tex.getW() + extraW, tex.getH() + extraH));
        }

        List<gg.essential.elementa.renderer.impl.Packing> packings = original.call(padded, maxAtlasSize, discardStep, mask, obj);
        List<gg.essential.elementa.renderer.impl.Packing> shifted = new ArrayList<>(packings.size());
        for (gg.essential.elementa.renderer.impl.Packing packing : packings) {
            List<gg.essential.elementa.renderer.impl.PackingEntry> entries = packing.getEntries();
            List<gg.essential.elementa.renderer.impl.PackingEntry> shiftedEntries = new ArrayList<>(entries.size());
            for (gg.essential.elementa.renderer.impl.PackingEntry entry : entries) {
                int id = entry.getId();
                int padX = (id >= 0 && id < count) ? padXs[id] : 0;
                int padY = (id >= 0 && id < count) ? padYs[id] : 0;
                shiftedEntries.add(new gg.essential.elementa.renderer.impl.PackingEntry(id, entry.getX() + padX, entry.getY() + padY));
            }
            shifted.add(new gg.essential.elementa.renderer.impl.Packing(packing.getAtlasWidth(), packing.getAtlasHeight(), shiftedEntries));
        }
        return shifted;
    }
}
