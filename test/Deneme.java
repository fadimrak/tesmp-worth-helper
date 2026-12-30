package xyz.fadimrak.fiyat;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.*;
import net.minecraft.world.item.alchemy.*;
import net.minecraft.world.item.component.*;
import net.minecraft.world.item.enchantment.*;
import xyz.fadimrak.fiyat.Fiyatlar.Tur;

/** Oyunu açmadan gerçek eşya sınıflarıyla dener. derle.sh çalıştırır, jar'a girmez. */
final class Deneme {
    static int gecen;
    static void esit(Object beklenen, Object olan) {
        if (!Objects.equals(beklenen, olan)) throw new AssertionError("beklenen " + beklenen + ", olan " + olan);
        gecen++;
    }
    static String is() { return Tarayici.tur + " " + Tarayici.aranan + " " + Tarayici.ilkSayfa; }
    static ItemStack esya(Item tur, int adet, String... yazi) {
        ItemStack e = new ItemStack(tur, adet);
        e.set(DataComponents.LORE, new ItemLore(Arrays.stream(yazi).map(y -> (Component) Component.literal(y)).toList()));
        return e;
    }

    public static void main(String[] a) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        var kayitlar = net.minecraft.data.registries.VanillaRegistries.createWorldLookup();
        net.minecraft.core.registries.BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(kayitlar).forEach(p -> p.apply());

        esit("deger: ~32$", Fiyatlar.sade("§fᴅᴇɢᴇʀ: §a~32$"));
        esit("siparis pazari", Fiyatlar.sade("\uf808\ue006SİPARİŞ PAZARI"));
        esit(1042.0, Fiyatlar.sayi("1,042", null));
        esit(6.9e6, Fiyatlar.sayi("6.9", "m"));
        esit(0.5, Fiyatlar.sayi("0,5", null));
        esit(1_250_000.0, Fiyatlar.sayi("1.250.000", null));

        // Sunucunun DEĞER satırı ilan fiyatı sanılmamalı; ihale fiyatı yığına bölünmeli
        esit(3.0, Fiyatlar.birim(Tur.AH, List.of("ᴅᴇɢᴇʀ: ~32$", "", "ꜰɪʏᴀᴛ: 192$", "Satıcı: x"), 64));
        esit(5.0, Fiyatlar.birim(Tur.AH, List.of("Fiyat: 320$ (tanesi 5$)"), 64));
        esit(1500.0, Fiyatlar.birim(Tur.AH, List.of("Fiyat: 1.5K$"), 1));
        esit(90.0, Fiyatlar.birim(Tur.ORDER, List.of("Toplam: 9K$", "Teslim: 10/100", "Fiyat: 90$"), 64));
        esit(90.0, Fiyatlar.birim(Tur.ORDER, List.of("Ödenen: 5$", "Adet fiyatı: $90"), 1));
        esit(Double.NaN, Fiyatlar.birim(Tur.AH, List.of("Fiyat: " + "9".repeat(400) + "$"), 1)); // sonsuz
        esit(Double.NaN, Fiyatlar.birim(Tur.AH, List.of("ᴅᴇɢᴇʀ: ~32$", "Sayfa 1/8", "Adet: 64"), 64));

        esit(Tur.AH, Fiyatlar.basliktan("\ue006İhale Evi")); esit(Tur.ORDER, Fiyatlar.basliktan("Siparişler")); esit(null, Fiyatlar.basliktan("Sandık"));
        esit(true, Fiyatlar.listeDegil("Sipariş Deposu")); esit(false, Fiyatlar.listeDegil("Sipariş Pazarı"));
        esit(Tur.AH, Fiyatlar.komuttan("ah elmas")); esit(null, Fiyatlar.komuttan("ah sell 50")); esit(Tur.ORDER, Fiyatlar.komuttan("siparis")); esit(null, Fiyatlar.komuttan("sell"));

        // En ucuz / en pahalı, eskiyen fiyatın yenilenmesi
        var f = new Fiyatlar(); String red = Fiyatlar.anahtar(new ItemStack(Items.REDSTONE));
        for (int p : new int[]{128, 64, 192}) f.ilan(Tur.AH, esya(Items.REDSTONE, 64, "Fiyat: " + p + "$"), 1000);
        for (int p : new int[]{2, 5, 3}) f.ilan(Tur.ORDER, esya(Items.REDSTONE, 1, "Fiyat: " + p + "$"), 1000);
        esit(1.0, f.bul(Tur.AH, red, 1000).birim()); esit(5.0, f.bul(Tur.ORDER, red, 1000).birim());
        f.ilan(Tur.AH, esya(Items.REDSTONE, 1, "Fiyat: 4$"), 2000 + Fiyatlar.ESKI);
        esit(4.0, f.bul(Tur.AH, red, 2000 + Fiyatlar.ESKI).birim());
        esit(null, f.bul(Tur.ORDER, red, 2000 + Fiyatlar.SIL));

        // Siparişin istediği adet: tutar yığının tamamı için yazılmaz, dolan sipariş sayılmaz
        esit(2267, Fiyatlar.kalan(List.of("Alıcı: x", "Tanesi: 3$", "Teslim edilen: 733/3,000"))); esit(1500, Fiyatlar.kalan(List.of("ᴛᴇꜱʟɪᴍ ᴇᴅɪʟᴇɴ: 500/2K"))); esit(-1, Fiyatlar.kalan(List.of("Teslim edilen: 5/5"))); esit(0, Fiyatlar.kalan(List.of("Tanesi: 3$")));
        var alim = new Fiyatlar(); String blok = Fiyatlar.anahtar(new ItemStack(Items.NETHERITE_BLOCK));
        for (String[] x : new String[][]{{"36,000", "0/3"}, {"35,000", "0/12"}, {"36,000", "1/3"}, {"99,000", "4/4"}}) alim.ilan(Tur.ORDER, esya(Items.NETHERITE_BLOCK, 1, "Tanesi: " + x[0] + "$", "Teslim edilen: " + x[1]), 1000);
        esit(new Fiyatlar.Kayit(36000, 1000, 3), alim.bul(Tur.ORDER, blok, 1000)); esit(3, alim.bul(Tur.ORDER, blok, 1000).gecerli(64)); esit(2, alim.bul(Tur.ORDER, blok, 1000).gecerli(2));
        esit(64, new com.google.gson.Gson().fromJson("{\"birim\":5,\"t\":1}", Fiyatlar.Kayit.class).gecerli(64)); // 1.3.6'nın kayıt dosyası

        // Yalnızca tesmp.net ve alt alan adları
        for (String x : List.of("tesmp.net", "play.tesmp.net", "PLAY.TeSMP.net:25565", "tesmp.net.")) esit(true, Fiyatlar.tesmp(x));
        for (String x : List.of("tesmp.net.example.org", "not-tesmp.net", "tesmp.net.example.org:25565", "example.org", "tesmpxnet", "")) esit(false, Fiyatlar.tesmp(x));
        esit(false, Fiyatlar.simgeli("Sipariş sandığı")); esit(true, Fiyatlar.simgeli("\uf808Siparişler 1/20"));

        // Yıpranmış alet kayda girmez
        ItemStack kazma = esya(Items.DIAMOND_PICKAXE, 1, "Fiyat: 1$"); kazma.setDamageValue(100);
        f.ilan(Tur.AH, kazma, 1000); esit(null, f.bul(Tur.AH, Fiyatlar.anahtar(new ItemStack(Items.DIAMOND_PICKAXE)), 1000));

        // Sunucudan kaydedilen gerçek /ah sayfası
        String ihale = "\uf808\ue006\uf804İhale evi 1/84\uf80b\ue009\uf80c\ue073\uf826İlan";
        esit(Tur.AH, Fiyatlar.basliktan(ihale)); esit("ihale evi 1/84", Fiyatlar.asilBaslik(ihale));
        esit(false, Fiyatlar.listeDegil("\uf808Siparişler 1/9\uf80b\ue009Sipariş ver")); esit(true, Fiyatlar.listeDegil("\uf808Sipariş ver\uf80b"));
        esit(10.93, Fiyatlar.birim(Tur.AH, List.of("", "───────────────", "Fiyat: 700$", "Tanesi: 10.93$ (64 adet)", "Satıcı: x", "Kalan süre: 1g 23s", "", "Satın almak için sol tıkla."), 64));
        esit(4000.0, Fiyatlar.birim(Tur.AH, List.of("Fiyat: 4,000$", "Tanesi: 4,000$ (1 adet)"), 1));

        // Sayfa çevirme: yalnız son sıradaki düğme, ilan adı "Sonraki sayfa" olsa bile değil
        var s = new java.util.ArrayList<>(java.util.Collections.nCopies(54, ItemStack.EMPTY));
        esit(0, Fiyatlar.sayfa(s));
        ItemStack ileri = esya(Items.ARROW, 1, "Sayfa 2/84"), geri = esya(Items.ARROW, 1, "Sayfa 83/84"), kat = esya(Items.CHEST, 1, "» Tümü", "  Bloklar");
        ileri.set(DataComponents.CUSTOM_NAME, Component.literal("Sonraki sayfa")); geri.set(DataComponents.CUSTOM_NAME, Component.literal("Önceki sayfa")); kat.set(DataComponents.CUSTOM_NAME, Component.literal("Kategori"));
        s.set(3, ileri); esit(-1, Fiyatlar.sonrakiYeri(s)); esit(1, Fiyatlar.sayfa(s));
        ItemStack dev = esya(Items.ARROW, 1, "Sayfa 99999999999/2"); dev.set(DataComponents.CUSTOM_NAME, Component.literal("Sonraki sayfa")); s.set(52, dev); Fiyatlar.sayfa(s); // çökmemesi yeter
        s.set(52, ileri); esit(52, Fiyatlar.sonrakiYeri(s)); esit(1, Fiyatlar.sayfa(s));
        ItemStack sahte = esya(Items.ARROW, 1, "Fiyat: 5$"); sahte.set(DataComponents.CUSTOM_NAME, Component.literal("Sonraki sayfa"));
        s.set(52, sahte); esit(-1, Fiyatlar.sonrakiYeri(s));
        s.set(52, ItemStack.EMPTY); s.set(45, geri); esit(84, Fiyatlar.sayfa(s)); esit(-1, Fiyatlar.sonrakiYeri(s));
        s.set(46, kat); esit(true, Fiyatlar.kategoriTumu(s));
        kat.set(DataComponents.LORE, new ItemLore(List.of(Component.literal("  Tümü"), Component.literal("» Bloklar")))); esit(false, Fiyatlar.kategoriTumu(s));

        // Aramada bulunmayan eşyanın eski fiyatı silinir, "yok" diye bilinir
        var g = new Fiyatlar(); g.gor(Tur.AH, "x", 5, 0, 1000); esit(0L, g.gorulme(Tur.AH, "x"));
        g.aramaBitti(Tur.AH, "x", new Fiyatlar.Kayit(9, 2000, 0), 2000); esit(9.0, g.bul(Tur.AH, "x", 2000).birim()); esit(2000L, g.gorulme(Tur.AH, "x"));
        g.aramaBitti(Tur.AH, "x", null, 3000); esit(null, g.bul(Tur.AH, "x", 3000)); esit(0L, g.gorulme(Tur.ORDER, "x"));
        esit(false, Fiyatlar.aramaVar(s)); ItemStack ara = new ItemStack(Items.OAK_SIGN); ara.set(DataComponents.CUSTOM_NAME, Component.literal("Arama: redstone")); s.set(47, ara); esit(true, Fiyatlar.aramaVar(s));

        // Tarama sırası: bütün order (3 dk) → en yeni ilanlar (1 dk) → bakılmamış eşya → bütün ihale (10 dk) → eskiyen eşya (5 dk)
        long z0 = System.currentTimeMillis(), dk = 60_000; var t = new Fiyatlar(); Tarayici.iste(new ItemStack(Items.REDSTONE));
        Tarayici.sec(t, z0); esit("ORDER null false", is()); t.tam.put(Tur.ORDER, z0); Tarayici.tamSonraki.put(Tur.ORDER, z0 + 3 * dk);
        Tarayici.sec(t, z0); esit("AH redstone false", is()); t.aramaBitti(Tur.AH, "redstone", null, z0); // order'da ayrıca aranmaz
        Tarayici.sec(t, z0); esit("AH null false", is()); t.tam.put(Tur.AH, z0); Tarayici.tamSonraki.put(Tur.AH, z0 + 10 * dk);
        Tarayici.sec(t, z0 + 1); esit("null null false", is());
        Tarayici.sec(t, z0 + dk); esit("AH null true", is());
        Tarayici.sec(t, z0 + dk + 1); esit("null null false", is());
        Tarayici.sec(t, z0 + 3 * dk); esit("ORDER null false", is()); Tarayici.tamSonraki.put(Tur.ORDER, z0 + 4 * dk); // yarıda kesildi: 1 dk bekler
        Tarayici.sec(t, z0 + 3 * dk); esit("AH null true", is());
        Tarayici.sec(t, z0 + 4 * dk); esit("ORDER null false", is()); t.tam.put(Tur.ORDER, z0 + 4 * dk); Tarayici.tamSonraki.put(Tur.ORDER, z0 + 7 * dk);
        Tarayici.sec(t, z0 + 5 * dk + 1); esit("AH null true", is());
        Tarayici.sec(t, z0 + 5 * dk + 2); esit("AH redstone false", is());

        // Gizli menünün sesi: tarama sürerken ve hemen ardından susar, başka ses ve gerçek sandık susmaz
        Tarayici.tur = Tur.AH; esit(true, Tarayici.taramaSesi("item.book.page_turn", z0)); esit(true, Tarayici.taramaSesi("block.chest.open", z0)); esit(false, Tarayici.taramaSesi("entity.player.levelup", z0));
        Tarayici.tur = null; Tarayici.sessiz = z0 + 1000; esit(true, Tarayici.taramaSesi("block.chest.close", z0 + 999)); esit(false, Tarayici.taramaSesi("block.chest.close", z0 + 1000));
        Tarayici.komut("ah"); esit(false, Tarayici.taramaSesi("block.chest.open", z0)); // oyuncu kendi /ah yazdı
        for (Tur o : new Tur[]{null, Tur.AH}) { // tarama boştayken de sürerken de oyuncunun menüsü beklenir
            Tarayici.tur = o; Tarayici.sonraki = 0; long once = System.currentTimeMillis(); Tarayici.komut("ah");
            esit(null, Tarayici.tur); esit(true, Tarayici.sonraki >= once + 5000);
        }
        long uzak = System.currentTimeMillis() + 300_000; Tarayici.sonraki = uzak; Tarayici.komut("ah"); esit(uzak, Tarayici.sonraki); // uzun beklemeyi kısaltmaz
        // Menü yoldayken /tpa yazılırsa geç gelen /ah gizlenir, oyuncunun kendi /ah'ı ve başka liste gizlenmez
        for (String k : List.of("tpa biri", "ah", "ah sell 50", "siparis")) for (boolean yolda : new boolean[]{true, false}) {
            Tarayici.gec = null; Tarayici.tur = Tur.AH; Tarayici.yolda = yolda; Tarayici.komut(k); long s1 = System.currentTimeMillis();
            esit(yolda && !k.equals("ah"), Tarayici.gecikti(ihale, s1)); esit(false, Tarayici.gecikti("\ue006Siparişler 1/9", s1)); esit(false, Tarayici.gecikti("Sandık", s1)); esit(false, Tarayici.gecikti(ihale, s1 + 5001));
            esit(false, Tarayici.gecikti("\ue006İhale Onay", s1)); // oyuncunun kendi satış onayı
        }
        Tarayici.gec = null;
        // Adı "ihale" olan gerçek sandık gizlenmez; sağ tıklamanın hemen ardından gelse bile pazar menüsü gizlenir
        long s2 = System.currentTimeMillis(); esit(false, Tarayici.kendiSandigi("İhale", s2 + 60_000)); Tarayici.kullandi();
        esit(true, Tarayici.kendiSandigi("İhale", s2)); esit(true, Tarayici.kendiSandigi("Sipariş sandığı", s2)); esit(false, Tarayici.kendiSandigi(ihale, s2));
        esit("Ateş Kılıcı", Fiyatlar.ad("§x§f§fAteş§r Kılıcı \uf808§")); esit("Rüzgâr Patlaması", Fiyatlar.ad("Rüzgâr Patlaması")); esit("", Fiyatlar.ad("§c\ue006"));
        var yer = new net.minecraft.world.phys.Vec3(-10.5, 64, 7.5);
        esit(true, Tarayici.bloktan(-12.5, 64.5, 7.5, yer)); esit(true, Tarayici.bloktan(-12, 64.5, 7.5, yer)); // tek, çift sandık
        esit(false, Tarayici.bloktan(-10.5, 64, 7.5, yer)); esit(false, Tarayici.bloktan(-10.375, 64, 7.5, yer)); esit(false, Tarayici.bloktan(-10.5, 64.5, 7.5, yer.add(0, 0.5, 0))); // blok ortasında, yürürken, basamak üstünde duran oyuncu

        // Dosya arka planda, sırayla yazılır: son yazılan kalır, geçici dosya kalmaz
        var klasor = java.nio.file.Files.createTempDirectory("tesmp"); var hedef = klasor.resolve("a.json"); java.util.concurrent.Future<?> sonYazma = null;
        for (int i = 0; i <= 50; i++) sonYazma = Dosya.yaz(hedef, "ş" + i);
        sonYazma.get(); esit("ş50", java.nio.file.Files.readString(hedef));
        try (var l = java.nio.file.Files.list(klasor)) { esit(1L, l.count()); }
        java.nio.file.Files.delete(hedef); java.nio.file.Files.delete(klasor);

        // Eşya ayrımı
        var buyuler = kayitlar.lookupOrThrow(Registries.ENCHANTMENT);
        ItemStack k1 = new ItemStack(Items.ENCHANTED_BOOK), k2 = new ItemStack(Items.ENCHANTED_BOOK);
        for (var x : List.of(k1, k2)) { var m = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY); m.set(buyuler.getOrThrow(x == k1 ? Enchantments.MENDING : Enchantments.UNBREAKING), 1); x.set(DataComponents.STORED_ENCHANTMENTS, m.toImmutable()); }
        esit("enchanted_book[minecraft:mending=1]", Fiyatlar.anahtar(k1)); esit(false, Fiyatlar.anahtar(k1).equals(Fiyatlar.anahtar(k2)));
        esit("potion|minecraft:strength", Fiyatlar.anahtar(PotionContents.createItemStack(Items.POTION, Potions.STRENGTH)));
        ItemStack siparis = k1.copy(); siparis.set(DataComponents.CUSTOM_NAME, Component.literal("Onarım x3,000").withStyle(ChatFormatting.AQUA)); esit(Fiyatlar.anahtar(k1), Fiyatlar.anahtar(siparis));
        ItemStack sp = new ItemStack(Items.SPAWNER), sp5 = new ItemStack(Items.SPAWNER); sp.set(DataComponents.CUSTOM_NAME, Component.literal("İskelet Spawner")); sp5.set(DataComponents.CUSTOM_NAME, Component.literal("İskelet Spawner x5")); esit(Fiyatlar.anahtar(sp), Fiyatlar.anahtar(sp5));
        esit(3.0, Fiyatlar.birim(Tur.ORDER, List.of("Alıcı: x", "Tanesi: 3$", "Teslim edilen: 733/3,000", "Kalan süre: 2g 23s", "", "Teslim etmek için tıkla."), 64));
        ItemStack ors = new ItemStack(Items.DIAMOND); ors.set(DataComponents.CUSTOM_NAME, Component.literal("canım elmasım")); esit("diamond", Fiyatlar.anahtar(ors));
        ItemStack menu = new ItemStack(Items.DIAMOND); menu.set(DataComponents.CUSTOM_NAME, Component.literal(menu.getItemName().getString() + " x64").withStyle(ChatFormatting.AQUA)); esit("diamond", Fiyatlar.anahtar(menu));
        ItemStack shard = new ItemStack(Items.DIAMOND_PICKAXE); shard.set(DataComponents.CUSTOM_NAME, Component.literal("Shard Kazması").withStyle(ChatFormatting.GOLD)); esit("diamond_pickaxe|shard kazmasi", Fiyatlar.anahtar(shard));
        ItemStack shard2 = new ItemStack(Items.DIAMOND_PICKAXE); shard2.set(DataComponents.CUSTOM_NAME, Component.literal("Shard " + shard2.getItemName().getString()).withStyle(ChatFormatting.GOLD)); esit(false, "diamond_pickaxe".equals(Fiyatlar.anahtar(shard2))); // adı düz kazmanınkini içeriyor
        ItemStack sise = new ItemStack(Items.OMINOUS_BOTTLE), sise5 = sise.copy(); sise5.set(DataComponents.OMINOUS_BOTTLE_AMPLIFIER, new OminousBottleAmplifier(4)); esit("ominous_bottle|0", Fiyatlar.anahtar(sise)); esit("ominous_bottle|4", Fiyatlar.anahtar(sise5));
        ItemStack kutu = new ItemStack(Items.SHULKER_BOX); esit("shulker_box", Fiyatlar.anahtar(kutu));
        kutu.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.DIAMOND)))); esit(null, Fiyatlar.anahtar(kutu));

        esit("0.5$", Fiyatlar.yaz(0.5)); esit("100$", Fiyatlar.yaz(100)); esit("1,250$", Fiyatlar.yaz(1250)); esit("15.3K$", Fiyatlar.yaz(15300)); esit("2M$", Fiyatlar.yaz(2e6)); esit("10K$", Fiyatlar.yaz(10000)); esit("0.025$", Fiyatlar.yaz(0.025)); esit("20$", Fiyatlar.yaz(20));
        System.out.println(gecen + " deneme geçti");
    }
}
