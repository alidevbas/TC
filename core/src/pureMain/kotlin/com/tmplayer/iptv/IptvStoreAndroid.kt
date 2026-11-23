package com.tmplayer.iptv

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import java.io.File

/** Android's one open of the store, the way [com.tmplayer.data.SettingsStore] opens its own. */
private object IptvFile {
    @Volatile
    private var store: DataStore<Preferences>? = null

    fun get(context: Context): DataStore<Preferences> = store ?: synchronized(this) {
        store ?: PreferenceDataStoreFactory.create(
            produceFile = { File(context.applicationContext.filesDir, "datastore/${IptvStore.FILE_NAME}") },
        ).also { store = it }
    }
}

/** Every screen builds its own [IptvStore] from a context; they all share this instance. */
fun IptvStore(context: Context): IptvStore = IptvStore(IptvFile.get(context))
