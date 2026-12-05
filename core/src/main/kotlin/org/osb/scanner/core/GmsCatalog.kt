package org.osb.scanner.core

/**
 * One family of Google-service APIs an app may depend on.
 *
 * [prefixes] are DEX type descriptors, e.g. `Lcom/google/firebase/messaging/`.
 * A type belongs to the category whose prefix matches it most specifically.
 */
class Category(
    val id: String,
    val labelEn: String,
    val labelAr: String,
    val prefixes: List<String>,
) {
    init {
        require(id.isNotEmpty() && id.none { it == ':' || it == ';' || it.isWhitespace() }) {
            "Invalid category id: '$id'"
        }
        require(prefixes.isNotEmpty()) { "Category '$id' has no prefixes" }
        require(prefixes.all { it.startsWith("L") && it.endsWith("/") }) {
            "Prefixes of '$id' must look like 'Lcom/example/'"
        }
    }
}

/**
 * Hand-written catalog of Google-service type prefixes.
 *
 * It is a starting point that needs validation against real apps. Bump [version]
 * whenever the content changes, so cached scan results get refreshed.
 */
class GmsCatalog(
    val version: Int,
    val categories: List<Category>,
    /**
     * Broad "catch-all" categories. An app whose only categories are these shows that a Google
     * library is present but not which service it is for; the report counts such apps separately.
     */
    val genericCategoryIds: Set<String> = emptySet(),
) {

    private val byPrefixLongestFirst: List<Pair<String, Category>>
    private val rawPrefixes: List<ByteArray>
    private val byId: Map<String, Category>

    init {
        val all = categories.flatMap { c -> c.prefixes.map { it to c } }
        val duplicates = all.groupBy({ it.first }, { it.second.id }).filterValues { it.size > 1 }
        require(duplicates.isEmpty()) { "Prefix listed in several categories: ${duplicates.keys}" }
        require(categories.map { it.id }.toSet().size == categories.size) { "Duplicate category ids" }

        byPrefixLongestFirst = all.sortedByDescending { it.first.length }
        rawPrefixes = all.map { it.first.toByteArray(Charsets.US_ASCII) }
        byId = categories.associateBy { it.id }
        val unknown = genericCategoryIds.filter { it !in byId }
        require(unknown.isEmpty()) { "Generic categories not in the catalog: $unknown" }
    }

    fun category(id: String): Category? = byId[id]

    /** Label in Arabic when [language] is "ar", English otherwise. Unknown ids come back unchanged. */
    fun label(id: String, language: String): String {
        val c = byId[id] ?: return id
        return if (language.equals("ar", ignoreCase = true)) c.labelAr else c.labelEn
    }

    /** The most specific category for a type descriptor such as `Lcom/google/firebase/messaging/Foo;`. */
    fun classify(descriptor: String): Category? {
        for ((prefix, category) in byPrefixLongestFirst) {
            if (descriptor.startsWith(prefix)) return category
        }
        return null
    }

    /** Cheap byte-level check used before decoding a descriptor into a String. */
    fun matchesAny(buf: ByteArray, start: Int, length: Int): Boolean {
        for (p in rawPrefixes) {
            if (p.size > length) continue
            var i = 0
            while (i < p.size && buf[start + i] == p[i]) i++
            if (i == p.size) return true
        }
        return false
    }

    companion object {
        val default: GmsCatalog = GmsCatalog(
            version = 2,
            categories = listOf(
                Category(
                    "push", "Push notifications (FCM)", "الإشعارات الفورية (FCM)",
                    listOf(
                        "Lcom/google/firebase/messaging/",
                        "Lcom/google/firebase/iid/",
                        "Lcom/google/android/gms/gcm/",
                        "Lcom/google/android/gms/cloudmessaging/",
                    ),
                ),
                Category(
                    "integrity", "Play Integrity / SafetyNet", "Play Integrity / SafetyNet",
                    listOf(
                        "Lcom/google/android/play/core/integrity/",
                        "Lcom/google/android/play/integrity/",
                        "Lcom/google/android/gms/safetynet/",
                        "Lcom/google/firebase/appcheck/",
                    ),
                ),
                Category(
                    "play_license", "Play licensing trace (PairIP / LVL)", "أثر ترخيص Play (PairIP / LVL)",
                    listOf(
                        "Lcom/pairip/",
                        "Lcom/google/android/vending/licensing/",
                        "Lcom/android/vending/licensing/",
                    ),
                ),
                Category(
                    "sms_otp", "SMS code retrieval (SMS Retriever)", "قراءة رمز الرسائل (SMS Retriever)",
                    listOf("Lcom/google/android/gms/auth/api/phone/"),
                ),
                Category(
                    "sign_in", "Google sign-in / accounts", "تسجيل الدخول بحساب Google",
                    listOf(
                        "Lcom/google/android/gms/auth/",
                        "Lcom/google/android/gms/signin/",
                        "Lcom/google/android/gms/identity/",
                        "Lcom/google/android/gms/fido/",
                        "Lcom/google/android/libraries/identity/googleid/",
                        "Lcom/google/firebase/auth/",
                    ),
                ),
                Category(
                    "maps", "Maps and Places", "الخرائط والأماكن",
                    listOf(
                        "Lcom/google/android/gms/maps/",
                        "Lcom/google/maps/android/",
                        "Lcom/google/android/libraries/places/",
                    ),
                ),
                Category(
                    "location", "Fused location", "الموقع (Fused Location)",
                    listOf("Lcom/google/android/gms/location/"),
                ),
                Category(
                    "ads", "Ads and consent", "الإعلانات والموافقة",
                    listOf(
                        "Lcom/google/android/gms/ads/",
                        "Lcom/google/android/ump/",
                        "Lcom/google/ads/",
                    ),
                ),
                Category(
                    "analytics", "Analytics and crash reporting", "التحليلات وتقارير الأعطال",
                    listOf(
                        "Lcom/google/firebase/analytics/",
                        "Lcom/google/firebase/crashlytics/",
                        "Lcom/google/firebase/perf/",
                        "Lcom/google/android/gms/measurement/",
                        "Lcom/google/android/gms/analytics/",
                        "Lcom/google/android/datatransport/",
                    ),
                ),
                Category(
                    "billing", "Play Billing", "الفوترة من Play",
                    listOf(
                        "Lcom/android/billingclient/",
                        "Lcom/android/vending/billing/",
                        "Lcom/google/android/vending/",
                    ),
                ),
                Category(
                    "install_referrer", "Play Install Referrer", "مُحيل التثبيت من Play",
                    listOf("Lcom/android/installreferrer/"),
                ),
                Category(
                    "play_core", "Play Core (in-app update, review, split install)", "Play Core (التحديث والمراجعة داخل التطبيق)",
                    listOf("Lcom/google/android/play/core/"),
                ),
                Category(
                    "games", "Play Games", "Play Games",
                    listOf("Lcom/google/android/gms/games/"),
                ),
                Category(
                    "mlkit", "ML Kit / Vision", "ML Kit / الرؤية الحاسوبية",
                    listOf(
                        "Lcom/google/mlkit/",
                        "Lcom/google/android/gms/vision/",
                        "Lcom/google/android/odml/",
                    ),
                ),
                Category(
                    "cast", "Google Cast", "Google Cast",
                    listOf("Lcom/google/android/gms/cast/"),
                ),
                Category(
                    "wallet", "Wallet and payments", "المحفظة والدفع",
                    listOf(
                        "Lcom/google/android/gms/wallet/",
                        "Lcom/google/android/gms/pay/",
                        "Lcom/google/android/gms/tapandpay/",
                    ),
                ),
                Category(
                    "firebase_other", "Other Firebase services", "خدمات Firebase الأخرى",
                    listOf("Lcom/google/firebase/"),
                ),
                Category(
                    "gms_core", "Core GMS client libraries", "مكتبات GMS الأساسية",
                    listOf("Lcom/google/android/gms/"),
                ),
            ),
            genericCategoryIds = setOf("gms_core", "firebase_other"),
        )
    }
}
