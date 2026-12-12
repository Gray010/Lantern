package com.gray.lantern

import android.app.Application
import android.content.Context

// One Ble, Store and Runner shared by the activity and the foreground service.
class LanternApp : Application() {
    val ble by lazy { Ble(this) }
    val store by lazy { Store(getSharedPreferences("lantern.v1", Context.MODE_PRIVATE)) }
    val runner by lazy { Runner(this, ble, store) }
}
