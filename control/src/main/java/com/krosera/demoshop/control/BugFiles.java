package com.krosera.demoshop.control;

import java.util.List;

/**
 * Where each bug lives in the shop sources, and its panel title. The controller decides "is this bug fixed?"
 * by comparing exactly these paths with the baseline tag, and reintroduces a bug by reverting the fix that touched them.
 */
final class BugFiles {

    private static final String JAVA = "shop/src/main/java/com/krosera/demoshop/";

    record Bug(int id, String title, String rootCause, List<String> paths) {
    }

    static final List<Bug> ALL = List.of(
            new Bug(1, "Boş adreste NullPointerException", "Girdi", List.of(JAVA + "order/AddressNormalizer.java")),
            new Bug(2, "Tarih formatı parse hatası (dd/MM vs MM/dd)", "Girdi",
                    List.of(JAVA + "order/DeliveryDateParser.java")),
            new Bug(3, "Sayfalamada off-by-one, son kayıt kayboluyor", "Kod mantığı",
                    List.of(JAVA + "catalog/CatalogPager.java")),
            new Bug(4, "Yanlış config anahtarı, arama cache'i kapalı", "Konfigürasyon",
                    List.of("shop/src/main/resources/catalog-cache.yml")),
            new Bug(5, "Stok düşümünde yarış durumu", "Eşzamanlılık", List.of(JAVA + "inventory/")),
            new Bug(6, "Ödeme sağlayıcısı timeout", "Dış servis", List.of(JAVA + "payment/PaymentGatewayClient.java")),
            new Bug(7, "100 yaş üstü doğum tarihi reddediliyor", "İş kuralı", List.of(JAVA + "user/AgeRule.java")),
            new Bug(8, "Ödeme endpoint'inde 500 (taksit 0)", "Kod mantığı · korumalı akış (ödeme)",
                    List.of(JAVA + "payment/InstallmentCalculator.java")));

    private BugFiles() {
    }

    static Bug of(int id) {
        return ALL.stream().filter(b -> b.id() == id).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown bug " + id));
    }
}
