package xyz.fadimrak.fiyat;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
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
    private static final long KULLANIM = 1_000L, BAKIS = 3_000L; // sağ tıkladığı ya da az önce bakmaya başladığı sandık açılabilir
    private static final long ARTIK = 500L;                  // geç gelen menünün ardından oyuncununki gelebilir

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
    static boolean yolda;                            // sunucudan menü bekleniyor
    static Tur gec;                                  // vazgeçilen taramanın hâlâ gelebilecek menüsü
    static long gecSon;
    private static AbstractContainerMenu atik;       // geç gelip gizlenen, sunucuda kapatılacak menü
    private static long atikSon, kullandi, bakis;
    private static BlockPos bakilan;                 // oyuncunun baktığı sandık vb.
    static long sessiz;                              // tarama bitse de menü sesleri bu ana kadar susturulur

    private Tarayici() {}

    /** Eşyayı arama sırasına koyar. */
    static void iste(ItemStack e) {
        String a = Fiyatlar.anahtar(e);
        if (a != null && !e.is(Items.ENCHANTED_BOOK)) // kitap büyüsüyle aranamıyor, bütün liste taramasından gelir
        {
            String ad = Fiyatlar.ad(e.getItemName().getString());
            if (!ad.isEmpty()) istenen.put(a, new Istek(ad, System.currentTimeMillis()));
        }
    }

    static void tik(Minecraft mc, Fiyatlar fiyatlar) {
        long simdi = System.currentTimeMillis();
        if (mc.player == null || !TesmpFiyat.tesmp()) { tur = null; menu = null; gec = null; yolda = false; sonraki = simdi + 10_000; return; }
        izle(mc, simdi);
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
            okundu = true; yolda = false;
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
            sayfa++; okundu = false; yolda = true; son = simdi + CEVAP;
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
        gonderiyor = yolda = true;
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

    static void kullandi() { kullandi = System.currentTimeMillis(); }

    private static void izle(Minecraft mc, long simdi) {
        if (mc.options.keyUse.isDown()) kullandi = simdi;
        BlockPos b = mc.hitResult instanceof BlockHitResult h && mc.player.level().getBlockEntity(h.getBlockPos()) != null ? h.getBlockPos() : null;
        if (mc.gui.screen() != null || !Objects.equals(b, bakilan)) { bakilan = b; bakis = simdi; }
    }

    /**
     * Oyuncu yürürken, kazarken veya eşya kullanırken menüye tıklanmaz: normal oyunda da ikisi aynı anda olamaz.
     * Sandık açılırken de komut, tıklama ve kapatma yollanmaz: sunucu o sırada açık olan menüyü, yani sandığı kapatır.
     */
    private static boolean mesgul(Minecraft mc) {
        long simdi = System.currentTimeMillis();
        return mc.player.input.getMoveVector().lengthSquared() > 0 || mc.player.input.keyPresses.jump() || mc.options.keyAttack.isDown()
            || simdi < kullandi + KULLANIM || bakilan != null && simdi < bakis + BAKIS;
    }

    static void komut(String k) {
        if (gonderiyor) return;
        var mc = Minecraft.getInstance();
        if (tur != null) birak(mc);
        artik(mc, true);
        if (Fiyatlar.komuttan(k) == gec) gec = null; // aynı listeyi kendi istedi: geç gelen onunkinden ayırt edilemez, gösterilir
        if (gec == null) sessiz = 0; // oyuncunun kendi açtığı menü sesli olsun
        // Oyuncunun açtığı menü gelene kadar tarama başlamaz, yoksa o menüyü kapatır ya da kendisininki sanıp gizler
        sonraki = Math.max(sonraki, System.currentTimeMillis() + CEVAP);
    }

    /** Geç gelen menüyü sunucuda da kapatır. Kapatma paketi o an açık olan menüyü kapatır, bu yüzden oyuncununki yoldaysa beklenir. */
    static void artik(Minecraft mc, boolean hemen) {
        if (atik == null) return;
        long simdi = System.currentTimeMillis();
        if (mc.player == null || mc.player.containerMenu != atik) { atik = null; return; }
        if (!hemen && !(mc.gui.screen() instanceof AbstractContainerScreen<?>) && (simdi < atikSon || simdi < kullandi + KULLANIM)) return;
        menuKapat(mc, atik);
        atik = null;
    }

    private static void menuKapat(Minecraft mc, AbstractContainerMenu m) {
        mc.player.connection.send(new ServerboundContainerClosePacket(m.containerId));
        mc.player.containerMenu = mc.player.inventoryMenu;
    }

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
        if (menu != null && mc.player != null && mc.player.containerMenu == menu) menuKapat(mc, menu);
        if (tur != null) sessiz = System.currentTimeMillis() + SES;
        if (tur != null && yolda) { gec = tur; gecSon = System.currentTimeMillis() + CEVAP; sure = Math.max(sure, CEVAP); }
        tur = null; menu = null; yolda = false;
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

    /** Tarama yarıda kesildi ama istediği menü yeni mi geliyor? */
    static boolean gecikti(String baslik, long simdi) {
        // Satış onayı gibi liste olmayan ekranı tarama istememiştir, oyuncununkidir
        return tur == null && gec != null && Fiyatlar.basliktan(baslik) == gec && simdi < gecSon && !Fiyatlar.listeDegil(baslik);
    }

    /** Adı "ihale" olan gerçek sandık mı? Sunucu başlıktaki menü simgelerini kaldırırsa tarama yine çalışsın diye yeni tıklama da aranır. */
    static boolean kendiSandigi(String baslik, long simdi) {
        return simdi < kullandi + CEVAP && !Fiyatlar.simgeli(baslik);
    }

    /** Sunucu menü açınca mixin sorar: bu, taramanın istediği menüyse ekrana verilmez. */
    public static boolean al(MenuType<?> tip, Minecraft mc, int no, String yeniBaslik) {
        if (mc.player == null) return false;
        Tur t = Fiyatlar.basliktan(yeniBaslik);
        long simdi = System.currentTimeMillis();
        if (kendiSandigi(yeniBaslik, simdi)) return false;
        boolean gecikti = gecikti(yeniBaslik, simdi);
        if (!gecikti && (tur == null || t != tur)) return false;
        // Sunucu bu menüyü açarken oyuncunun sandığını kapattı: ekranda kalırsa içine eşya konmaz
        var onceki = mc.player.containerMenu;
        if (onceki != mc.player.inventoryMenu && onceki != menu && onceki != atik) mc.player.clientSideCloseContainer();
        var yeni = tip.create(no, mc.player.getInventory());
        mc.player.containerMenu = yeni;
        yolda = false;
        if (gecikti) { gec = null; atik = yeni; atikSon = simdi + ARTIK; sessiz = simdi + SES; }
        else { menu = yeni; baslik = yeniBaslik; }
        return true;
    }
}
