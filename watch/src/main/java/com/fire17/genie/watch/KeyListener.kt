package com.fire17.genie.watch

import android.content.Context
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMap
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.WearableListenerService

   
                                                                                                                       
                                                                                                                  
                                                                                                                      
   
class KeyListener : WearableListenerService() {
    override fun onDataChanged(events: DataEventBuffer) {
        for (e in events) {
            if (e.dataItem.uri.path != WatchKey.PATH) continue
            when (e.type) {
                DataEvent.TYPE_CHANGED -> take(this, DataMapItem.fromDataItem(e.dataItem).dataMap)
                DataEvent.TYPE_DELETED -> take(this, DataMap().apply { putString("mode", "none") })
            }
        }
        WatchKey.changed?.invoke()
    }

    companion object {
        fun take(ctx: Context, m: DataMap): String =
            WatchKey.fromPhone(ctx, m.getString("mode") ?: "", m.getString("url") ?: "", m.getString("key") ?: "")
    }
}
