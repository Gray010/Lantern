package com.gray.lantern

import android.app.Application
import android.content.Context

// One Ble, Store and Runner shared by the activity, the service and the tile.
class LanternApp : Application() {
    val ble by lazy { Ble(this) }
    val store by lazy { Store(getSharedPreferences("lantern.v1", Context.MODE_PRIVATE)) }
    val runner by lazy { Runner(this, ble, store) }
    val art by lazy { Art(this) }
    val autoSync by lazy { AutoSync(this) }
    var visible = false // MainActivity is on screen

    override fun onCreate() {
        super.onCreate()
        if (store.autoSync) autoSync.enable(true)
    }
}
