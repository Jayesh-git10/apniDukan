package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        UserEntity::class,
        ShopEntity::class,
        ProductEntity::class,
        InventoryTransactionEntity::class,
        CustomerEntity::class,
        OrderEntity::class,
        OrderItemEntity::class,
        AiLogEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class ApniDukanDatabase : RoomDatabase() {
    abstract fun dao(): ApniDukanDao

    companion object {
        @Volatile
        private var INSTANCE: ApniDukanDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE users ADD COLUMN role TEXT NOT NULL DEFAULT 'SHOP_OWNER'")
                db.execSQL("ALTER TABLE users ADD COLUMN phone TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE users ADD COLUMN linkedShopId INTEGER NOT NULL DEFAULT 0")
            }
        }

        fun getInstance(context: Context): ApniDukanDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    ApniDukanDatabase::class.java,
                    "apnidukan.db"
                ).addMigrations(MIGRATION_1_2)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
