# MudLog 混淆规则
# 应用未开启 minifyEnabled，此文件仅作占位与未来扩展。

# Gson 通过反射读写 FieldDef / Map，保留模型类与其字段名
-keep class com.mudlog.data.model.** { *; }
-keep class com.mudlog.data.db.RecordEntity { *; }

# Gson 泛型签名
-keepattributes Signature
-keepattributes *Annotation*

# Room 生成的实现类
-keep class * extends androidx.room.RoomDatabase { *; }
-dontwarn androidx.room.paging.**
