package com.frameflow.studio.core.database.di

import android.content.Context
import androidx.room.Room
import com.frameflow.studio.core.database.FrameflowDatabase
import com.frameflow.studio.core.database.ProjectDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object DatabaseModule {
    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): FrameflowDatabase =
        Room.databaseBuilder(context, FrameflowDatabase::class.java, "frameflow.db").build()

    @Provides
    fun projectDao(database: FrameflowDatabase): ProjectDao = database.projectDao()
}
