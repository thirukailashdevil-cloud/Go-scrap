package com.zovial.goscrap.data.model

data class ScrapMaterial(
    val code: String,
    val name: String,
    val note: String,
    val detail: String,
)

object MaterialsCatalog {
    val items = listOf(
        ScrapMaterial(
            code = "PAP",
            name = "Paper",
            note = "Newspapers, office paper & books",
            detail = "Keep paper clean and dry. Separate laminated sheets and food-soiled paper before collection.",
        ),
        ScrapMaterial(
            code = "PET",
            name = "Plastic",
            note = "Bottles, containers & rigid plastics",
            detail = "Empty and rinse containers. Keep plastic types separated when possible; the team will assess suitability.",
        ),
        ScrapMaterial(
            code = "MET",
            name = "Metal",
            note = "Aluminium, copper & steel",
            detail = "Separate metal items from other scrap. Flag sharp edges and heavy pieces to the pickup team.",
        ),
        ScrapMaterial(
            code = "EEE",
            name = "E-Waste",
            note = "Devices, cables & electronics",
            detail = "Back up and erase personal data before handing over devices. Flag batteries and damaged electronics for safe handling.",
        ),
        ScrapMaterial(
            code = "GLS",
            name = "Glass",
            note = "Bottles, jars & glass materials",
            detail = "Rinse bottles and jars. Pack broken glass securely and clearly label it for the collection team.",
        ),
        ScrapMaterial(
            code = "PAP_20",
            name = "Cardboard",
            note = "Boxes, cartons & packaging",
            detail = "Flatten clean, dry boxes and remove plastic inserts. Keep wet or food-soiled cardboard separate.",
        ),
        ScrapMaterial(
            code = "TEX",
            name = "Textile",
            note = "Clothing, fabric & household linen",
            detail = "Bundle clean, dry textiles. Separate reusable clothing from damaged fabric for recycling or upcycling assessment.",
        ),
        ScrapMaterial(
            code = "BLK",
            name = "Custom Bulk Scrap",
            note = "Communities, vendors & businesses",
            detail = "Share material types, estimated volume and access details. Our team will coordinate an assessment.",
        ),
    )

    val timeWindows = listOf(
        "Morning: 9am\u201312pm",
        "Afternoon: 12pm\u20134pm",
        "Evening: 4pm\u20137pm",
    )

    val corporateRegistry = listOf(
        "ENTITY" to "ZOVIAL IMPERIUM PRIVATE LIMITED",
        "CIN" to "U46909TN2026PTC191132",
        "GST" to "33AACCZ9515A1ZK",
        "DPIIT" to "DIPP270780 (Valid upto 18-03-2036)",
        "UDYAM" to "UDYAM-TN-02-0470604",
        "ADDRESS" to "Old Washermenpet, Chennai, Tamil Nadu - 600021",
    )
}
