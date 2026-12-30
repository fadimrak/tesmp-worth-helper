# TeSMP Worth Helper

TeSMP için Fabric istemci modu (Minecraft 26.3 ve 26.4). Eşyanın üstüne gelince DEĞER satırının altında ihaledeki en ucuz ve siparişlerdeki en pahalı fiyatı gösterir:

```
DEĞER: ~32$
AH EN UCUZ: 96$ (tanesi 1.5$) 3 dk önce
ORDER EN PAHALI: 64$ (tanesi 1$) şimdi
```

Sipariş elindeki yığından azını istiyorsa tutar yalnızca istediği kadarı için yazılır: `108K$ (3 adet, tanesi 36K$)`.

Fiyatları `/ah` ve `/siparis` menülerinden arka planda, ekran açmadan kendisi okur:

| Ne | Sıklık |
|---|---|
| İhaleye yeni konan ilanlar | 1 dk |
| Bütün siparişler | 3 dk |
| Envanterindeki ve üstüne geldiğin eşyalar | 5 dk |
| Bütün ihale | 10 dk |

Yürürken, kazarken, eşya kullanırken veya sandık açıkken bekler. Yalnızca "Sonraki sayfa" düğmesine tıklar, hiçbir şey satın almaz. Yalnızca `tesmp.net` adreslerinde çalışır.

**F10** otomatik taramayı açıp kapatır.

## Kurulum

Fabric Loader 0.20.1+, Fabric API ve Java 25 gerekir. [Releases](https://github.com/fadimrak/tesmp-worth-helper/releases/latest) sayfasından oyun sürümüne uyan jar'ı indirip `mods` klasörüne koy: `mc26.3` ya da `mc26.4`.

## Derleme

`derle.sh` Linux'ta, Modrinth App'in kurduğu oyun dosyalarıyla (Fabric Loader 0.20.1) derler, denemeleri çalıştırır ve jar'ı üretir:

```bash
bash derle.sh 26.4   # ya da 26.3
```

JDK yoksa Eclipse derleyicisiyle: `ECJ=/yol/ecj.jar bash derle.sh`
