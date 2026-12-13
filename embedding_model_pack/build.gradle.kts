plugins {
    id("com.android.asset-pack")
}

assetPack {
    packName.set("embedding_model_pack")
    dynamicDelivery {
        deliveryType.set("install-time")
    }
}
