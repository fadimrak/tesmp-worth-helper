package xyz.fadimrak.fiyat;

import java.text.Normalizer;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.enchantment.ItemEnchantments;

/** Menü yazısından fiyat çıkarma ve görülen fiyatları saklama. Oyun ekranına bağlı değildir, Deneme.java bunu dener. */
final class Fiyatlar {
    enum Tur { AH, ORDER }

    /** Adet başına fiyat, en son görüldüğü an (ms) ve siparişin daha kaç adet istediği (0: bilinmiyor ya da ihale). */
    record Kayit(double birim, long t, int kalan) {
        /** Bu fiyat yığının kaç adedi için geçerli? */
        int gecerli(int adet) { return kalan > 0 ? Math.min(adet, kalan) : adet; }
    }

    /** Bu süreden uzun zamandır görülmeyen iyi fiyat, daha kötü ama yeni bir fiyata yerini bırakır. */
    static final long ESKI = 15 * 60_000L;
    static final long SIL = 24 * 3_600_000L;

    final Map<Tur, Map<String, Kayit>> kayit = new HashMap<>(Map.of(Tur.AH, new HashMap<>(), Tur.ORDER, new HashMap<>()));
    /** Listenin baştan sona en son tarandığı an. */
    final Map<Tur, Long> tam = new HashMap<>();
    /** Adıyla aranıp bütün ilanları görülen eşyalar ve arandığı an. */
    final Map<Tur, Map<String, Long>> arandi = Map.of(Tur.AH, new HashMap<>(), Tur.ORDER, new HashMap<>());

    /** Bu eşyanın bütün ilanlarının en son görüldüğü an, hiç görülmediyse 0. */
    long gorulme(Tur tur, String anahtar) { return Math.max(tam.getOrDefault(tur, 0L), arandi.get(tur).getOrDefault(anahtar, 0L)); }

    /** Eşyanın bütün ilanları görüldü: eski fiyatı sil, bulunanı yaz (null: hiç ilan yok). */
    void aramaBitti(Tur tur, String anahtar, Kayit bulunan, long simdi) {
        if (bulunan == null) kayit.get(tur).remove(anahtar); else kayit.get(tur).put(anahtar, bulunan);
        arandi.get(tur).put(anahtar, simdi);
    }

    /** İhalede en ucuzu, siparişte en pahalıyı tutar. */
    void gor(Tur tur, String anahtar, double birim, int kalan, long simdi) {
        kayit.get(tur).merge(anahtar, new Kayit(birim, simdi, kalan), (eski, yeni) -> {
            // shortcut: aynı fiyatlı siparişlerin en büyüğü tutulur, adetleri toplanmaz; toplamak gerekirse siparişleri tek tek sakla
            boolean iyi = tur == Tur.AH ? birim <= eski.birim : birim > eski.birim || birim == eski.birim && kalan >= eski.kalan;
            return iyi || simdi - eski.t > ESKI ? yeni : eski;
        });
    }

    Kayit bul(Tur tur, String anahtar, long simdi) {
        Kayit k = anahtar == null ? null : kayit.get(tur).get(anahtar);
        return k == null || simdi - k.t > SIL ? null : k;
    }

    // ---- Yazı ----

    private static final String KUCUK = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘʀꜱᴛᴜᴠᴡʏᴢ", DUZ = "abcdefghijklmnoprstuvwyz";

    /** Renk kodu, menü simgesi, küçük büyük harf (ᴅᴇɢᴇʀ) ve Türkçe harf farkını siler: "ᴅᴇĞᴇʀ: ~32$" → "deger: ~32$" */
    static String sade(String s) {
        s = s.replaceAll("§.", "").replaceAll("\\p{Co}", "").toLowerCase(Locale.of("tr"));
        StringBuilder b = new StringBuilder(s.length());
        for (char c : s.toCharArray()) { int i = KUCUK.indexOf(c); b.append(i < 0 ? c : DUZ.charAt(i)); }
        return Normalizer.normalize(b, Normalizer.Form.NFKD).replaceAll("\\p{M}", "").replace('ı', 'i').strip();
    }

    /** Komuta yazılacak eşya adı. Renk kodu (§) içeren komutu sunucu kabul etmez, oyuncuyu atabilir. */
    static String ad(String s) { return s.replaceAll("§.", "").replaceAll("[\\p{C}§]", "").strip(); }

    private static final Pattern PARA = Pattern.compile("(\\$)?\\s*(\\d[\\d.,]*)\\s*(k|m|b)?(?![a-z])\\s*(\\$)?");
    private static final Pattern BIRIM = Pattern.compile("birim|tane|adet|her biri|/ ?ad");
    private static final Pattern ETIKET = Pattern.compile("fiyat|ucret|bedel");
    /** Eşyanın sunucuya satış değeri ve kişisel tutarlar ilan fiyatı değildir. */
    private static final Pattern ILGISIZ = Pattern.compile("deger|vergi|bakiye|paran|kazan|odenen|odendi|harca|komisyon");

    static double sayi(String s, String ek) {
        // Sunucu 1,042 ve 6.9M yazıyor: virgül binlik, nokta ondalık. "0,5" gibi tek virgüllü kısa kesir de ondalık sayılır
        s = s.replaceAll("[.,]+$", "");
        s = s.matches("\\d+,\\d{1,2}") ? s.replace(',', '.') : s.replace(",", "");
        if (s.indexOf('.') != s.lastIndexOf('.')) s = s.replace(".", ""); // 1.250.000
        return Double.parseDouble(s) * (ek == null ? 1 : switch (ek) { case "k" -> 1e3; case "m" -> 1e6; default -> 1e9; });
    }

    /** Satırdaki en küçük $ tutarı, yoksa NaN. "320$ (tanesi 5$)" satırında adet fiyatı her zaman küçük olandır. */
    private static double para(String satir) {
        double en = Double.NaN;
        Matcher m = PARA.matcher(satir);
        while (m.find()) if (m.group(1) != null || m.group(4) != null) {
            double d = sayi(m.group(2), m.group(3));
            if (d > 0 && Double.isFinite(d) && !(en <= d)) en = d; // sonsuz fiyat dosyaya yazılırken oyunu çökertir
        }
        return en;
    }

    /** İlanın adet başına fiyatı, bulunamazsa NaN. İhalede yazan tutar bütün yığının, siparişte tek eşyanın fiyatı sayılır. */
    static double birim(Tur tur, List<String> yazi, int adet) {
        double etiketli = Double.NaN, baska = Double.NaN;
        for (String ham : yazi) {
            String s = sade(ham);
            if (ILGISIZ.matcher(s).find()) continue;
            double d = para(s);
            if (Double.isNaN(d)) continue;
            if (BIRIM.matcher(s).find()) return d;
            if (s.contains("toplam") && tur == Tur.ORDER) continue;
            if (ETIKET.matcher(s).find()) { if (Double.isNaN(etiketli)) etiketli = d; }
            else if (Double.isNaN(baska)) baska = d;
        }
        double d = Double.isNaN(etiketli) ? baska : etiketli;
        return tur == Tur.AH ? d / Math.max(1, adet) : d;
    }

    private static final Pattern TESLIM = Pattern.compile("teslim edilen: (\\d[\\d.,]*)([kmb])?/(\\d[\\d.,]*)([kmb])?");

    /** Siparişin daha kaç adet istediği: "Teslim edilen: 733/3,000" → 2267. Dolduysa -1, yazmıyorsa 0. */
    static int kalan(List<String> yazi) {
        for (String s : yazi) {
            Matcher m = TESLIM.matcher(sade(s));
            if (!m.find()) continue;
            double k = sayi(m.group(3), m.group(4)) - sayi(m.group(1), m.group(2));
            return k > 0 ? (int) k : -1;
        }
        return 0;
    }

    // ---- Menü ----

    /** Mod yalnızca TeSMP'de çalışır: tesmp.net ve alt alan adları. "tesmp.net.baska.com" ve "not-tesmp.net" değil. */
    static boolean tesmp(String adres) {
        return ServerAddress.parseString(adres).getHost().toLowerCase(Locale.ROOT).matches("(.+\\.)?tesmp\\.net\\.?");
    }

    /** Pazar başlıklarında, oyuncunun örste yazamayacağı menü simgeleri vardır. */
    static boolean simgeli(String baslik) { return baslik.codePoints().anyMatch(c -> Character.getType(c) == Character.PRIVATE_USE); }

    /** Depo, kendi ilanların, sipariş verme adımları gibi pazar listesi olmayan sayfalar. */
    private static final Pattern LISTE_DEGIL = Pattern.compile("depo|ilanlarim|siparislerim|gecmis|onay|yeni|olustur|\\bver\\b|\\bsec|miktar|adet|teslim|\\bsat\\b|iptal");

    static boolean listeDegil(String baslik) { return LISTE_DEGIL.matcher(asilBaslik(baslik)).find(); }

    /** Sunucu düğme yazılarını da başlığa koyuyor ("İhale evi 1/84 … İlan"): menü simgelerinden önceki ilk yazı asıl başlıktır. */
    static String asilBaslik(String baslik) {
        for (String b : baslik.split("\\p{Co}+")) if (!b.isBlank()) return sade(b);
        return "";
    }

    static Tur basliktan(String baslik) {
        String s = asilBaslik(baslik);
        return s.contains("siparis") || s.contains("order") ? Tur.ORDER : s.contains("ihale") || s.contains("auction") ? Tur.AH : null;
    }

    /** Oyuncunun yazdığı komut hangi listeyi açar? Liste açmayan komutlarda null. */
    static Tur komuttan(String komut) {
        String[] p = sade(komut).split("\\s+", 2);
        if (p.length > 1 && p[1].matches("(sell|sat|depo|ver)\\b.*")) return null;
        return switch (p[0]) { case "ah", "ihale" -> Tur.AH; case "order", "orders", "siparis" -> Tur.ORDER; default -> null; };
    }

    private static final Pattern SAYFA = Pattern.compile("(\\d{1,6})/\\d+");

    private static int dugme(List<ItemStack> esyalar, String ad) {
        for (int i = Math.max(0, esyalar.size() - 9); i < esyalar.size(); i++) // düğmeler son sırada, ilanlara asla tıklanmaz
            if (sade(esyalar.get(i).getHoverName().getString()).equals(ad)) return i;
        return -1;
    }

    /** "Sonraki sayfa" düğmesinin yeri, son sayfada -1. */
    static int sonrakiYeri(List<ItemStack> esyalar) {
        int i = dugme(esyalar, "sonraki sayfa");
        return i >= 0 && yazi(esyalar.get(i)).stream().anyMatch(y -> sade(y).matches("sayfa \\d+/\\d+")) ? i : -1; // örste ad verilmiş eşya değil
    }

    /** Açık sayfanın numarası, menü daha dolmadıysa 0. */
    static int sayfa(List<ItemStack> esyalar) {
        for (String ad : List.of("sonraki sayfa", "onceki sayfa")) {
            int i = dugme(esyalar, ad);
            Matcher m = SAYFA.matcher(i < 0 ? "" : String.join(" ", yazi(esyalar.get(i))));
            if (m.find()) return Integer.parseInt(m.group(1)) + (ad.startsWith("s") ? -1 : 1);
        }
        return esyalar.stream().allMatch(ItemStack::isEmpty) ? 0 : 1;
    }

    /** Menü bir aramanın sonucunu mu gösteriyor? */
    static boolean aramaVar(List<ItemStack> esyalar) {
        return esyalar.stream().skip(Math.max(0, esyalar.size() - 9)).anyMatch(e -> sade(e.getHoverName().getString()).startsWith("arama:"));
    }

    /** Menüde bir kategori seçiliyse liste eksiktir. */
    static boolean kategoriTumu(List<ItemStack> esyalar) {
        int i = dugme(esyalar, "kategori");
        return i < 0 || yazi(esyalar.get(i)).stream().map(Fiyatlar::sade).noneMatch(y -> y.startsWith("»") && !y.contains("tumu"));
    }

    // ---- Eşya ----

    static List<String> yazi(ItemStack e) {
        return e.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines().stream().map(c -> c.getString()).toList();
    }

    /** Aynı fiyatı paylaşan eşyalar aynı anahtarı alır: tür, büyüler, iksir, havai fişek süresi, özel ad. İçi dolu kutularda null. */
    static String anahtar(ItemStack e) {
        if (e.isEmpty()) return null;
        if (e.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).nonEmptyItems().iterator().hasNext()) return null;
        var canta = e.get(DataComponents.BUNDLE_CONTENTS);
        if (canta != null && !canta.isEmpty()) return null;
        StringBuilder b = new StringBuilder(BuiltInRegistries.ITEM.getKey(e.getItem()).getPath());
        var buyu = new TreeSet<String>();
        for (var tur : List.of(DataComponents.ENCHANTMENTS, DataComponents.STORED_ENCHANTMENTS))
            for (var g : e.getOrDefault(tur, ItemEnchantments.EMPTY).entrySet()) buyu.add(g.getKey().getRegisteredName() + "=" + g.getIntValue());
        if (!buyu.isEmpty()) b.append(buyu);
        var iksir = e.get(DataComponents.POTION_CONTENTS);
        if (iksir != null) {
            iksir.potion().ifPresent(p -> b.append('|').append(p.getRegisteredName()));
            if (!iksir.customEffects().isEmpty()) b.append(iksir.customEffects());
        }
        var fisek = e.get(DataComponents.FIREWORKS);
        if (fisek != null) b.append('|').append(fisek);
        var harita = e.get(DataComponents.MAP_ID);
        if (harita != null) b.append('|').append(harita);
        var sise = e.get(DataComponents.OMINOUS_BOTTLE_AMPLIFIER);
        if (sise != null) b.append('|').append(sise.value());
        // Spawner ve kafaların türü, Shard kazması gibi sunucu eşyalarının kendisi yalnızca addan belli olur.
        // Örste verilen ad (biçimsiz) ve menünün "Elmas x64" gibi yazdığı ad aynı eşyadır, anahtara girmez.
        var ad = e.get(DataComponents.CUSTOM_NAME);
        String asil = sade(e.getItemName().getString()), gorunen = sade(e.getHoverName().getString()).replaceFirst(" x[\\d.,]+$", ""); // siparişte "Kırılmazlık III x7"
        boolean addanBelli = e.is(Items.SPAWNER) || e.is(Items.PLAYER_HEAD);
        boolean sunucuAdi = ad != null && !e.is(Items.ENCHANTED_BOOK) && !gorunen.equals(asil) && (!ad.getStyle().isEmpty() || !ad.getSiblings().isEmpty());
        if (addanBelli || sunucuAdi) b.append('|').append(gorunen);
        return b.toString();
    }

    /** Menüdeki bir ilanı işler. Fiyatı okunabildiyse true. */
    boolean ilan(Tur tur, ItemStack e, long simdi) {
        double d = birim(tur, yazi(e), e.getCount());
        if (Double.isNaN(d)) return false;
        String a = anahtar(e);
        int kalan = tur == Tur.ORDER ? kalan(yazi(e)) : 0;
        if (a != null && !e.isDamaged() && kalan >= 0) gor(tur, a, d, kalan, simdi); // yıpranmış alet sağlamının fiyatını düşürmesin
        return true;
    }

    // ---- Gösterim ----

    /** 0.5 → 0.5$, 1250 → 1,250$, 15300 → 15.3K$ (sunucunun yazdığı gibi) */
    static String yaz(double d) {
        String ek = "";
        if (d >= 999_500) { d /= 1e6; ek = "M"; } else if (d >= 10_000) { d /= 1e3; ek = "K"; }
        String s = String.format(Locale.ROOT, d < 0.1 ? "%.3f" : d < 100 ? "%.2f" : ek.isEmpty() ? "%,.0f" : "%.1f", d);
        return (s.contains(".") ? s.replaceAll("\\.?0+$", "") : s) + ek + "$";
    }

    static String yas(long ms) {
        long dk = ms / 60_000;
        return dk < 1 ? "şimdi" : dk < 60 ? dk + " dk önce" : dk / 60 + " sa önce";
    }
}
