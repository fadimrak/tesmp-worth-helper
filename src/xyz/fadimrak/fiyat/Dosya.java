package xyz.fadimrak.fiyat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** Dosyaları oyunun ana iş parçacığını bekletmeden, geliş sırasıyla yazar. */
final class Dosya {
    private static final ExecutorService SIRA = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "tesmp-fiyat-yazici");
        t.setDaemon(true); // oyunun kapanmasını bekletmez
        return t;
    });

    private Dosya() {}

    static Future<?> yaz(Path dosya, String yazi) {
        return SIRA.submit(() -> {
            // Oyun yazma sırasında kapanırsa eski dosya sağlam kalır
            Path gecici = dosya.resolveSibling(dosya.getFileName() + ".tmp");
            try { Files.writeString(gecici, yazi); Files.move(gecici, dosya, StandardCopyOption.REPLACE_EXISTING); }
            catch (IOException e) { System.err.println("[tesmp-fiyat] yazılamadı: " + e); }
        });
    }
}
