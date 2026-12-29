package xyz.fadimrak.fiyat.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.MenuType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xyz.fadimrak.fiyat.Tarayici;

/** Taramanın istediği pazar menüsü ekrana gelmeden okunur. */
@Mixin(value = MenuScreens.class, remap = false)
abstract class MenuScreensMixin {
    @Inject(method = "create", at = @At("HEAD"), cancellable = true)
    private static void tesmpfiyat$gizle(MenuType<?> tip, Minecraft mc, int no, Component baslik, CallbackInfo c) {
        if (Tarayici.al(tip, mc, no, baslik.getString())) c.cancel();
    }
}
