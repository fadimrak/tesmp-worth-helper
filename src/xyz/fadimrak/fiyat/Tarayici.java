package xyz.fadimrak.fiyat;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import xyz.fadimrak.fiyat.Fiyatlar.Tur;

/**
 * /ah ve /siparis'i ekran açmadan sürekli gezer. Sıra: bütün siparişler (kısa sürer, sipariş aramalarını gereksiz kılar),
 * ihalenin en yeni sayfası, hiç bakılmamış eşyalar (envanterdekiler ve üstüne gelinenler adıyla aranır), bütün ihale, fiyatı eskiyen eşyalar. Oyuncu bir sandık açınca, komut yazınca pazar menüsünü hemen kapatıp bırakır.
 * Yalnızca "Sonraki sayfa" düğmesine tıklar.
 */
public final class Tarayici {
    private static final int SAYFA_TIK = 10;                 // sayfalar arası yarım saniye
    private static final long YENI = 60_000L;                // ihalenin 1. sayfası (en yeni ilanlar)
    private static final long TAZE = 5 * 60_000L;            // eşya bundan eskiyse yeniden aranır
    private static final long UNUT = 10 * 60_000L;           // bu kadar süredir görülmeyen eşya aranmaz
    private static final Map<Tur, Long> TAM = Map.of(Tur.AH, 10 * 60_000L, Tur.ORDER, 3 * 60_000L); // bütün liste: 85 ve 21 sayfa
    private static final long KOMUT_ARASI = 2_000L, TAM_KESILDI = 60_000L, ACILMADI = 5 * 60_000L, CEVAP = 5_000L;
    private static final long SES = 1_000L;                  // menü kapandıktan sonra sesi bu kadar gecikebilir

    private record Istek(String ad, long t) {}

    private static final Map<String, Istek> istenen = new LinkedHashMap<>(); // eşya anahtarı → aranacak ad
    private static final Map<String, Long> denendi = new HashMap<>();        // tür + anahtar: sonuçsuz arama hemen yinelenmesin

    static Tur tur;                                  // taranan liste, boştayken null
    static String aranan;                            // aranan eşyanın anahtarı, bütün liste taranırken null
    static boolean ilkSayfa;                         // yalnızca en yeni ilanlara bakılıyor
    static final Map<Tur, Long> tamSonraki = new HashMap<>(); // bütün listenin yeniden taranacağı an
    private static AbstractContainerMenu menu;
    private static String baslik;
    private static Fiyatlar gecici;
    private static int sayfa, bekle, cevapsiz;
    private static boolean okundu, eksiksiz, gonderiyor;
    private static long son, yeniSonraki;
    static long sonraki;                             // yeni tarama bundan önce başlamaz
    static long sessiz;                              // tarama bitse de menü sesleri bu ana kadar susturulur

    private Tarayici() {}

    /** Eşyayı arama sırasına koyar. */
    static void iste(ItemStack e) {
        String a = Fiyatlar.anahtar(e);
        if (a != null && !e.is(Items.ENCHANTED_BOOK)) // kitap büyüsüyle aranamıyor, bütün liste taramasından gelir
            istenen.put(a, new Istek(e.getItemName().getString(), System.currentTimeMillis()));
    }

    static void tik(Minecraft mc, Fiyatlar fiyatlar) {
        long simdi = System.currentTimeMillis();
        if (mc.player == null || !TesmpFiyat.tesmp()) { tur = null; menu = null; sonraki = simdi + 10_000; return; }
        if (mc.options.keyUse.isDown()) oyuncuMenusu(simdi, SES); // sağ tıkladığı sandık yolda olabilir
        if (tur == null) {
            if (simdi >= sonraki && mc.gui.screen() == null && !mesgul(mc)) basla(mc, fiyatlar, simdi);
            return;
        }
        // Sunucuda pazar açıkken envantere tıklamak eşyaları karıştırır: önce pazarı kapat
        if (mc.gui.screen() instanceof AbstractContainerScreen<?>) {
            // İstenen menü yoldaysa bekle, yoksa birazdan oyuncunun önüne açılır
            if (menu != null) birak(mc); else if (simdi > son) cevapYok(mc, simdi);
            return;
        }

        List<Slot> yerler = menu == null || mc.player.containerMenu != menu ? List.of() : menu.slots.stream().filter(y -> y.container != mc.player.getInventory()).toList();
        List<ItemStack> esyalar = yerler.stream().map(Slot::getItem).toList();
        if (Fiyatlar.sayfa(esyalar) != sayfa) {
            if (simdi > son) cevapYok(mc, simdi);
            return;
        }
        if (!okundu) {
            okundu = true;
            cevapsiz = 0;
            bekle = SAYFA_TIK;
            eksiksiz &= Fiyatlar.kategoriTumu(esyalar) && Fiyatlar.aramaVar(esyalar) == (aranan != null);
            int okunan = 0;
            for (ItemStack e : esyalar) { fiyatlar.ilan(tur, e, simdi); if (gecici.ilan(tur, e, simdi)) okunan++; }
            if (sayfa == 1) TesmpFiyat.dok(tur, baslik, esyalar, okunan);
        }
        if (--bekle > 0 || mesgul(mc)) return;
        // shortcut: dakikada 45'ten çok yeni ilan açılırsa fazlası bütün liste taramasına kalır, o zaman 2. sayfaya da bak
        if (ilkSayfa) { TesmpFiyat.kaydet(); kapat(mc, KOMUT_ARASI); return; }
        int ok = Fiyatlar.sonrakiYeri(esyalar);
        if (ok >= 0) {
            sayfa++; okundu = false; son = simdi + CEVAP;
            mc.gameMode.handleContainerInput(menu.containerId, yerler.get(ok).index, 0, ContainerInput.PICKUP, mc.player);
            return;
        }
        var yeni = gecici.kayit.get(tur);
        System.out.println("[tesmp-fiyat] " + tur + " " + (aranan == null ? "bütün liste" : aranan) + ": " + sayfa + " sayfa, " + yeni.size() + " çeşit" + (eksiksiz ? "" : ", eksik (kategori ya da arama beklenenden farklı)"));
        if (aranan != null) {
            denendi.put(tur + aranan, simdi);
            if (eksiksiz) fiyatlar.aramaBitti(tur, aranan, yeni.get(aranan), simdi);
        } else {
            if (eksiksiz && !yeni.isEmpty()) { fiyatlar.kayit.put(tur, yeni); fiyatlar.tam.put(tur, simdi); } // satılıp kalkan ilanlar da silinmiş olur
            tamSonraki.put(tur, simdi + TAM.get(tur));
        }
        TesmpFiyat.kaydet();
        kapat(mc, KOMUT_ARASI);
    }

    private static void basla(Minecraft mc, Fiyatlar fiyatlar, long simdi) {
        for (int i = 0; i < mc.player.getInventory().getContainerSize(); i++) iste(mc.player.getInventory().getItem(i));
        sec(fiyatlar, simdi);
        if (tur == null) return;
        String ad = aranan == null ? "" : " " + istenen.get(aranan).ad;
        menu = null; gecici = new Fiyatlar(); sayfa = 1; okundu = false; eksiksiz = true; son = simdi + CEVAP;
        gonderiyor = true;
        try { mc.player.connection.sendCommand((tur == Tur.AH ? "ah" : "siparis") + ad); } finally { gonderiyor = false; }
    }

    /** Sıradaki işi seçer, iş yoksa tur null kalır. */
    static void sec(Fiyatlar fiyatlar, long simdi) {
        istenen.values().removeIf(i -> simdi - i.t > UNUT);
        tur = null; aranan = null; ilkSayfa = false;
        if (simdi >= tamSonraki.getOrDefault(Tur.ORDER, 0L)) tur = Tur.ORDER;
        else if (fiyatlar.tam.containsKey(Tur.AH) && simdi >= yeniSonraki) { tur = Tur.AH; ilkSayfa = true; }
        else esyaSec(fiyatlar, simdi, true);
        if (tur == null && simdi >= tamSonraki.getOrDefault(Tur.AH, 0L)) tur = Tur.AH;
        if (tur == null) esyaSec(fiyatlar, simdi, false);
        if (tur == Tur.AH && aranan == null) yeniSonraki = simdi + YENI;
    }

    /** Aranacak eşyayı seçer: yeni ise hiç bakılmamışlardan, değilse fiyatı eskiyenlerden. */
    private static void esyaSec(Fiyatlar fiyatlar, long simdi, boolean yeni) {
        for (String a : istenen.keySet()) for (Tur t : Tur.values()) {
            long g = fiyatlar.gorulme(t, a);
            if (simdi - Math.max(g, denendi.getOrDefault(t + a, 0L)) > TAZE && (g == 0 || !yeni)) { tur = t; aranan = a; return; }
        }
    }

    /** Oyuncu yürürken, kazarken veya eşya kullanırken menüye tıklanmaz: normal oyunda da ikisi aynı anda olamaz. */
    private static boolean mesgul(Minecraft mc) {
        return mc.player.input.getMoveVector().lengthSquared() > 0 || mc.player.input.keyPresses.jump() || mc.options.keyAttack.isDown() || mc.options.keyUse.isDown();
    }

    static void komut() {
        if (gonderiyor) return;
        if (tur != null) birak(Minecraft.getInstance());
        sessiz = 0; // oyuncunun kendi açtığı menü sesli olsun
        oyuncuMenusu(System.currentTimeMillis(), CEVAP);
    }

    /** Oyuncunun açtığı menü gelene kadar tarama başlamaz, yoksa o menüyü kapatır ya da kendisininki sanıp gizler. */
    private static void oyuncuMenusu(long simdi, long sure) { sonraki = Math.max(sonraki, simdi + sure); }

    /** Oyuncu araya girdi: arama az sonra yinelenir, bütün liste biraz bekler ki sıra ötekine de gelsin. */
    static void birak(Minecraft mc) {
        if (tur != null && aranan == null && !ilkSayfa) tamSonraki.put(tur, System.currentTimeMillis() + TAM_KESILDI);
        kapat(mc, KOMUT_ARASI);
    }

    /** Menü gelmedi. Tek seferlik olabilir (sonuçsuz arama), üst üste olursa komut burada çalışmıyordur (ör. lobi). */
    private static void cevapYok(Minecraft mc, long simdi) {
        System.out.println("[tesmp-fiyat] " + tur + " " + (aranan == null ? "bütün liste" : aranan) + ": " + sayfa + ". sayfa gelmedi");
        if (aranan != null) denendi.put(tur + aranan, simdi);
        birak(mc);
        if (++cevapsiz >= 3) { cevapsiz = 0; sonraki = simdi + ACILMADI; }
    }

    private static void kapat(Minecraft mc, long sure) {
        if (menu != null && mc.player != null && mc.player.containerMenu == menu) {
            mc.player.connection.send(new ServerboundContainerClosePacket(menu.containerId));
            mc.player.containerMenu = mc.player.inventoryMenu;
        }
        if (tur != null) sessiz = System.currentTimeMillis() + SES;
        tur = null; menu = null;
        sonraki = System.currentTimeMillis() + sure;
    }

    /** Ses paketi gelince mixin sorar: bu, gizli menünün sesi mi? Paket önce ağ iş parçacığına uğrar, karar oyununkinde verilir. */
    public static boolean sustur(String ses, boolean menuden) {
        return menuden && Minecraft.getInstance().isSameThread() && taramaSesi(ses, System.currentTimeMillis());
    }

    static boolean taramaSesi(String ses, long simdi) {
        return (tur != null || simdi < sessiz) && (ses.contains("page_turn") || ses.contains("chest") || ses.contains("barrel"));
    }

    /** Gerçek sandığın sesi blok ortasından (çift sandıkta iki bloğun arasından) gelir, menününki oyuncunun durduğu yerden. */
    public static boolean bloktan(double x, double y, double z, Vec3 oyuncu) {
        return x * 2 % 1 == 0 && z * 2 % 1 == 0 && Math.abs(y % 1) == 0.5 && oyuncu.distanceToSqr(x, y, z) > 0.1;
    }

    /** Sunucu menü açınca mixin sorar: bu, taramanın beklediği menüyse ekrana verilmez. */
    public static boolean al(MenuType<?> tip, Minecraft mc, int no, String yeniBaslik) {
        if (tur == null || mc.player == null || Fiyatlar.basliktan(yeniBaslik) != tur) return false;
        baslik = yeniBaslik;
        menu = tip.create(no, mc.player.getInventory());
        mc.player.containerMenu = menu;
        return true;
    }
}
