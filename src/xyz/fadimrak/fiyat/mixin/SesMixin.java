package xyz.fadimrak.fiyat.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xyz.fadimrak.fiyat.Tarayici;

/** Sunucu, gizli açılan menü için de sandık ve sayfa sesi yollar. */
@Mixin(value = ClientPacketListener.class, remap = false)
abstract class SesMixin {
    @Inject(method = "handleSoundEvent", at = @At("HEAD"), cancellable = true)
    private void tesmpfiyat$ses(ClientboundSoundPacket p, CallbackInfo c) {
        var o = Minecraft.getInstance().player;
        if (o != null && Tarayici.sustur(p.getSound().value().location().getPath(), !Tarayici.bloktan(p.getX(), p.getY(), p.getZ(), o.position()))) c.cancel();
    }

    @Inject(method = "handleSoundEntityEvent", at = @At("HEAD"), cancellable = true)
    private void tesmpfiyat$varlikSesi(ClientboundSoundEntityPacket p, CallbackInfo c) {
        var o = Minecraft.getInstance().player;
        if (o != null && Tarayici.sustur(p.getSound().value().location().getPath(), p.getId() == o.getId())) c.cancel();
    }
}
