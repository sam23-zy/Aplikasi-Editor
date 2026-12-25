package com.frameflow.studio.core.ai.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import com.frameflow.studio.core.ai.cloud.AiCloudPreferences
import com.frameflow.studio.core.ai.cloud.AiKeysPreferences
import com.frameflow.studio.core.ai.cloud.AndroidNetworkCheck
import com.frameflow.studio.core.ai.cloud.CloudAccounts
import com.frameflow.studio.core.ai.cloud.CloudGate
import com.frameflow.studio.core.ai.cloud.CloudListener
import com.frameflow.studio.core.ai.cloud.GroqTranscriber
import com.frameflow.studio.core.ai.cloud.KeyCipher
import com.frameflow.studio.core.ai.cloud.KeystoreKeyCipher
import com.frameflow.studio.core.ai.cloud.NetworkCheck
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** The two cloud files, `ai_keys` and `ai_cloud`; neither is in the backup rules. */
@Module
@InstallIn(SingletonComponent::class)
internal object CloudStoresModule {
    @Provides
    @Singleton
    @AiKeysPreferences
    fun keys(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + SupervisorJob())) {
            context.preferencesDataStoreFile("ai_keys")
        }

    @Provides
    @Singleton
    @AiCloudPreferences
    fun cloud(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + SupervisorJob())) {
            context.preferencesDataStoreFile("ai_cloud")
        }
}

/** Binds the cloud pieces that have a fake in tests. */
@Module
@InstallIn(SingletonComponent::class)
abstract class CloudBindingsModule {
    @Binds
    abstract fun keyCipher(cipher: KeystoreKeyCipher): KeyCipher

    @Binds
    abstract fun cloudGate(accounts: CloudAccounts): CloudGate

    @Binds
    abstract fun networkCheck(check: AndroidNetworkCheck): NetworkCheck

    @Binds
    abstract fun cloudListener(transcriber: GroqTranscriber): CloudListener
}
