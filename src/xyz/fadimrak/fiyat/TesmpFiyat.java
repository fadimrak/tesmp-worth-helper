package xyz.fadimrak.fiyat;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.world.InteractionResult;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import xyz.fadimrak.fiyat.Fiyatlar.Kayit;
import xyz.fadimrak.fiyat.Fiyatlar.Tur;

/**
 * İhaledeki en ucuz ve siparişlerdeki en pahalı fiyatı eşyaların açıklamasına ekler.
 * Listeleri Tarayici kendiliğinden gezer, oyuncunun açtığı pazar sayfaları da okunur. F10 otomatik taramayı açıp kapatır.
 */
public final class TesmpFiyat implements ClientModInitializer {
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().setPrettyPrinting().create();
    private static final Path KLASOR = FabricLoader.getInstance().getConfigDir();
    private static final Path DOSYA = KLASOR.resolve("tesmp-fiyat.json");

    private static final Path KAPALI = KLASOR.resolve("tesmp-fiyat-kapali");   // dosya varsa otomatik tarama kapalı

    private static final Fiyatlar fiyatlar = new Fiyatlar();
    private boolean acik = !Files.exists(KAPALI);

    private Screen ekran;           // en son bakılan menü
    private Tur tur;                // o menünün listesi
    private Tur komutTuru;          // en son yazılan komutun açacağı liste
    private long komutZamani;
    private boolean degisti, dokuldu;
    private int tik;

    @Override
    public void onInitializeClient() {
        oku();
        var grup = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("tesmp-fiyat", "genel"));
        var tus = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.tesmp-fiyat.tarama", InputConstants.KEY_F10, grup));

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (tus.consumeClick()) degistir(mc);
            Tarayici.artik(mc, false);
            if (acik) Tarayici.tik(mc, fiyatlar);
            bak(mc);
        });
        ClientSendMessageEvents.COMMAND.register(k -> { komutTuru = Fiyatlar.komuttan(k); komutZamani = System.currentTimeMillis(); Tarayici.komut(k); });
        UseBlockCallback.EVENT.register((o, d, el, yer) -> { if (d.isClientSide()) Tarayici.kullandi(); return InteractionResult.PASS; });
        UseEntityCallback.EVENT.register((o, d, el, v, yer) -> { if (d.isClientSide()) Tarayici.kullandi(); return InteractionResult.PASS; });
        ItemTooltipCallback.EVENT.register((e, ctx, bayrak, satirlar) -> ekle(e, satirlar));
    }

    private void degistir(Minecraft mc) {
        acik = !acik;
        Tarayici.birak(mc);
        try { if (acik) Files.deleteIfExists(KAPALI); else Files.writeString(KAPALI, ""); }
        catch (IOException e) { System.err.println("[tesmp-fiyat] ayar yazılamadı: " + e); }
        if (mc.player != null) mc.player.sendOverlayMessage(Component.literal("TeSMP Fiyat: otomatik tarama " + (acik ? "açık" : "kapalı")));
    }

    static boolean tesmp() {
        var s = Minecraft.getInstance().getCurrentServer();
        return s != null && s.ip.toLowerCase(java.util.Locale.ROOT).contains("tesmp.net");
    }

    // ---- Menüden okuma ----

    private void bak(Minecraft mc) {
        if (++tik % 5 != 0) return;
        if (mc.player == null || !(mc.gui.screen() instanceof AbstractContainerScreen<?> s) || !tesmp()) {
            if (ekran != null) { ekran = null; tur = null; if (degisti) { degisti = false; kaydet(); } }
            return;
        }
        long simdi = System.currentTimeMillis();
        if (s != ekran) {
            String baslik = s.getTitle().getString();
            Tur t = Fiyatlar.basliktan(baslik);
            // Başlık söylemiyorsa: az önce yazılan komut, o da yoksa bir önceki sayfanın listesi (sayfa çevirme, arama)
            if (t == null) t = simdi - komutZamani < 5000 ? komutTuru : tur;
            ekran = s; tur = t; dokuldu = false;
        }
        if (tur == null) return;

        List<ItemStack> esyalar = s.getMenu().slots.stream().filter(y -> y.container != mc.player.getInventory()).map(Slot::getItem).filter(e -> !e.isEmpty()).toList();
        if (esyalar.isEmpty()) return;
        int okunan = 0;
        if (!Fiyatlar.listeDegil(s.getTitle().getString())) for (ItemStack e : esyalar) if (fiyatlar.ilan(tur, e, simdi)) okunan++;
        if (okunan > 0) degisti = true;
        if (!dokuldu) { dokuldu = true; dok(tur, s.getTitle().getString(), esyalar, okunan); }
    }

    /** Son görülen sayfanın ham yazısı. Sunucu menü biçimini değiştirirse okuma buna bakılarak düzeltilir. */
    static void dok(Tur tur, String baslik, List<ItemStack> esyalar, int okunan) {
        List<Object> l = new ArrayList<>();
        for (ItemStack e : esyalar) {
            if (e.isEmpty()) continue;
            double d = Fiyatlar.birim(tur, Fiyatlar.yazi(e), e.getCount());
            l.add(Map.of("ad", e.getHoverName().getString(), "adet", e.getCount(), "anahtar", String.valueOf(Fiyatlar.anahtar(e)), "yazi", Fiyatlar.yazi(e), "birim", String.valueOf(d)));
        }
        Dosya.yaz(KLASOR.resolve("tesmp-fiyat-son-" + tur.name().toLowerCase(java.util.Locale.ROOT) + ".json"), GSON.toJson(Map.of("baslik", baslik, "okunan", okunan, "esya", l)));
    }

    // ---- Açıklama ----

    private void ekle(ItemStack e, List<Component> satirlar) {
        if (!(Minecraft.getInstance().gui.screen() instanceof AbstractContainerScreen<?>) || !tesmp()) return;
        long simdi = System.currentTimeMillis();
        String a = Fiyatlar.anahtar(e);
        Kayit ah = fiyatlar.bul(Tur.AH, a, simdi), order = fiyatlar.bul(Tur.ORDER, a, simdi);
        int yer = satirlar.size();
        boolean degerVar = false;
        for (int i = 1; i < satirlar.size(); i++) if (Fiyatlar.sade(satirlar.get(i).getString()).startsWith("deger")) { yer = i + 1; degerVar = true; break; }
        if (ah == null && order == null && !degerVar) return; // menü düğmelerine yazma
        Tarayici.iste(e);
        satirlar.add(yer, satir("ᴀʜ ᴇɴ ᴜᴄᴜᴢ: ", fiyatlar.gorulme(Tur.AH, a) > 0, ah, e.getCount(), simdi));
        satirlar.add(yer + 1, satir("ᴏʀᴅᴇʀ ᴇɴ ᴘᴀʜᴀʟɪ: ", fiyatlar.gorulme(Tur.ORDER, a) > 0, order, e.getCount(), simdi));
    }

    /** DEĞER satırı gibi yığının toplamını yazar, yanına adet fiyatını koyar. */
    private static Component satir(String ad, boolean arandi, Kayit k, int adet, long simdi) {
        var c = Component.literal(ad).withStyle(ChatFormatting.WHITE);
        if (k == null) return c.append(Component.literal(arandi ? "yok" : "sırada").withStyle(ChatFormatting.GRAY));
        c.append(Component.literal(Fiyatlar.yaz(k.birim() * adet)).withStyle(ChatFormatting.GREEN));
        if (adet > 1) c.append(Component.literal(" (tanesi " + Fiyatlar.yaz(k.birim()) + ")").withStyle(ChatFormatting.GRAY));
        return c.append(Component.literal(" " + Fiyatlar.yas(simdi - k.t())).withStyle(ChatFormatting.DARK_GRAY));
    }

    // ---- Dosya ----

    private static void oku() {
        try {
            if (!Files.exists(DOSYA)) return;
            Map<Tur, Map<String, Kayit>> m = GSON.fromJson(Files.readString(DOSYA), new TypeToken<Map<Tur, Map<String, Kayit>>>() {}.getType());
            long simdi = System.currentTimeMillis();
            if (m != null) m.forEach((t, l) -> l.forEach((a, k) -> { if (simdi - k.t() < Fiyatlar.SIL) fiyatlar.kayit.get(t).put(a, k); }));
        } catch (IOException | RuntimeException e) {
            System.err.println("[tesmp-fiyat] kayıt okunamadı, sıfırdan başlanıyor: " + e);
        }
    }

    static void kaydet() { Dosya.yaz(DOSYA, GSON.toJson(fiyatlar.kayit)); } // metne burada çevrilir: liste yazılırken değişemez
}
