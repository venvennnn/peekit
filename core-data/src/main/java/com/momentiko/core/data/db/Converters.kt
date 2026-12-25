package com.momentiko.core.data.db

import androidx.room.TypeConverter
import com.momentiko.core.data.model.IndexStage
import com.momentiko.core.data.model.IndexStatus
import com.momentiko.core.data.model.MediaSource
import com.momentiko.core.data.model.MediaType

class MomentikoConverters {
    @TypeConverter fun fromMediaType(v: MediaType): String = v.name
    @TypeConverter fun toMediaType(v: String): MediaType = MediaType.valueOf(v)

    @TypeConverter fun fromMediaSource(v: MediaSource): String = v.name
    @TypeConverter fun toMediaSource(v: String): MediaSource = MediaSource.valueOf(v)

    @TypeConverter fun fromIndexStage(v: IndexStage): String = v.name
    @TypeConverter fun toIndexStage(v: String): IndexStage = IndexStage.valueOf(v)

    @TypeConverter fun fromIndexStatus(v: IndexStatus): String = v.name
    @TypeConverter fun toIndexStatus(v: String): IndexStatus = IndexStatus.valueOf(v)
}
