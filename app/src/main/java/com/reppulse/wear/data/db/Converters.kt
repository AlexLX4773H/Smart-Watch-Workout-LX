package com.reppulse.wear.data.db

import androidx.room.TypeConverter
import com.reppulse.wear.sensor.MotionProfileType

class Converters {
    @TypeConverter
    fun fromMotionProfileType(value: MotionProfileType): String = value.name

    @TypeConverter
    fun toMotionProfileType(raw: String?): MotionProfileType =
        MotionProfileType.fromNameOrDefault(raw)
}
