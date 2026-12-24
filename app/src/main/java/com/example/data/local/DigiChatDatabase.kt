package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.security.KeystoreManager
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(
    entities = [
        LocalIdentityEntity::class,
        ContactEntity::class,
        ConversationEntity::class,
        MessageEntity::class,
        MediaAttachmentEntity::class,
        CallLogEntity::class,
        SecurityAuditEventEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class DigiChatDatabase : RoomDatabase() {
    abstract fun identityDao(): IdentityDao
    abstract fun contactDao(): ContactDao
    abstract fun conversationDao(): ConversationDao
    abstract fun messageDao(): MessageDao
    abstract fun mediaDao(): MediaDao
    abstract fun callLogDao(): CallLogDao
    abstract fun auditDao(): AuditDao

    companion object {
        const val DB_NAME = "digichat_encrypted.db"

        fun createEncrypted(context: Context, keystoreManager: KeystoreManager): DigiChatDatabase {
            System.loadLibrary("sqlcipher")
            val passphrase = keystoreManager.getOrCreateDatabasePassphrase()
            val factory = SupportOpenHelperFactory(passphrase)
            return Room.databaseBuilder(
                context.applicationContext,
                DigiChatDatabase::class.java,
                DB_NAME
            )
                .openHelperFactory(factory)
                .fallbackToDestructiveMigration(dropAllTables = false)
                .build()
        }
    }
}
