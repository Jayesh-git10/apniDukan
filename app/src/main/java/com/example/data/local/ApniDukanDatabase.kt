package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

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
    version = 1,
    exportSchema = false
)
abstract class ApniDukanDatabase : RoomDatabase() {
    abstract fun dao(): ApniDukanDao

    companion object {
        @Volatile
        private var INSTANCE: ApniDukanDatabase? = null

        fun getInstance(context: Context): ApniDukanDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    ApniDukanDatabase::class.java,
                    "apnidukan.db"
                ).fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
