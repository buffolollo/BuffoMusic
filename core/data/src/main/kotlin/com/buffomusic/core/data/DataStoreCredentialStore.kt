package com.buffomusic.core.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.buffomusic.core.domain.CredentialStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

private val Context.credentialDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "buffomusic_credentials"
)

@Singleton
class DataStoreCredentialStore @Inject constructor(
    @ApplicationContext private val context: Context,
) : CredentialStore {

    override suspend fun get(key: String): String? =
        context.credentialDataStore.data.first()[stringPreferencesKey(key)]

    override suspend fun put(key: String, value: String) {
        context.credentialDataStore.edit { it[stringPreferencesKey(key)] = value }
    }

    override suspend fun remove(key: String) {
        context.credentialDataStore.edit { it.remove(stringPreferencesKey(key)) }
    }

    override suspend fun removeAll(prefix: String) {
        context.credentialDataStore.edit { prefs ->
            prefs.asMap().keys.filter { it.name.startsWith(prefix) }.forEach { prefs.remove(it) }
        }
    }
}
