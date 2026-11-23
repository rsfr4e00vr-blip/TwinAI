package com.twinai.app.device

/**
 * First-install role suggestion for the owner's two-phone TwinAI setup.
 *
 * The result is only applied when no role has ever been saved. A manual role
 * selection is therefore permanent until the owner changes it in the UI.
 */
object DeviceRoleDefaults {
    const val WAREHOUSE = "master"
    const val CLIENT = "client"

    fun recommendedRole(
        manufacturer: String?,
        brand: String?,
        model: String?,
        product: String?,
        device: String?,
    ): String? {
        val maker = manufacturer.normalized()
        val brandName = brand.normalized()
        val modelName = model.normalized()
        val productName = product.normalized()
        val deviceName = device.normalized()
        val all = listOf(maker, brandName, modelName, productName, deviceName).joinToString(" ")

        // OPPO Reno5 Lite is commonly reported by Android as model CPH2205.
        if (modelName == "cph2205" ||
            (maker.contains("oppo") && modelName.contains("reno5 lite"))) {
            return CLIENT
        }

        // Redmi 10C model variants include 220333QAG / 220333QNY; some builds
        // report the product/device codename "fog" instead of the retail name.
        if (modelName.contains("redmi 10c") ||
            Regex("""220333q[a-z0-9]*""").containsMatchIn(modelName) ||
            (brandName.contains("redmi") && productName.contains("fog")) ||
            (maker.contains("xiaomi") && deviceName == "fog") ||
            all.contains("redmi 10c")) {
            return WAREHOUSE
        }
        return null
    }

    private fun String?.normalized(): String =
        this.orEmpty().trim().lowercase().replace('_', ' ').replace('-', ' ')
}
