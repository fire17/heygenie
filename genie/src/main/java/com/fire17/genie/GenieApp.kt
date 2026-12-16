package com.fire17.genie

import android.app.Application
import android.content.Context
import computer.iroh.IrohAndroid
import rikka.shizuku.ShizukuProvider

                                                                                           
class GenieApp : Application() {
                                                                                                         
                                                                                                           
    override fun attachBaseContext(base: Context) {
        ShizukuProvider.disableAutomaticSuiInitialization()
        super.attachBaseContext(base)
    }

    override fun onCreate() {
        super.onCreate()
        IrohAndroid.installAndroidContext(this)
        Ask.migrate(this)                                                                                 
                                                                                      
                                                                                           
        Link.start(this)
        WatchBridge.resync(this)                                                                                                   
        ClipboardSync.attach(this)                                                         
        ScreenshotWatch.start(this)                                                                                
        if (BuildConfig.SHIZUKU_UI) ShizukuClipSource.start(this)                                                                   
    }
}
