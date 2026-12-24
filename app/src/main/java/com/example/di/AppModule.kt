package com.example.di

import android.content.Context
import com.example.R
import com.example.data.local.AuditDao
import com.example.data.local.CallLogDao
import com.example.data.local.ContactDao
import com.example.data.local.ConversationDao
import com.example.data.local.DigiChatDatabase
import com.example.data.local.IdentityDao
import com.example.data.local.MediaDao
import com.example.data.local.MessageDao
import com.example.security.KeystoreManager
import com.google.firebase.firestore.FirebaseFirestore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideJson(): Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = false
    }

    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .pingInterval(25, TimeUnit.SECONDS)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS) // WebSocket requires no read timeout
        .build()

    @Provides
    @Singleton
    fun provideFirestore(
        @ApplicationContext context: Context
    ): FirebaseFirestore = FirebaseFirestore.getInstance(
        context.getString(R.string.firestore_database_id)
    )

    @Provides
    @Singleton
    fun provideDatabase(
        @ApplicationContext context: Context,
        keystoreManager: KeystoreManager
    ): DigiChatDatabase = DigiChatDatabase.createEncrypted(context, keystoreManager)

    @Provides fun provideIdentityDao(db: DigiChatDatabase): IdentityDao = db.identityDao()
    @Provides fun provideContactDao(db: DigiChatDatabase): ContactDao = db.contactDao()
    @Provides fun provideConversationDao(db: DigiChatDatabase): ConversationDao = db.conversationDao()
    @Provides fun provideMessageDao(db: DigiChatDatabase): MessageDao = db.messageDao()
    @Provides fun provideMediaDao(db: DigiChatDatabase): MediaDao = db.mediaDao()
    @Provides fun provideCallLogDao(db: DigiChatDatabase): CallLogDao = db.callLogDao()
    @Provides fun provideAuditDao(db: DigiChatDatabase): AuditDao = db.auditDao()
}
