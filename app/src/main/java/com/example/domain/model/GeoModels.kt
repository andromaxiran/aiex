package com.example.domain.model

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class ToolMode(val titleFa: String) {
    PAN_ZOOM("جابه‌جایی و زوم"),
    DRAW_LAYER("ترسیم لایه"),
    EDIT_VERTEX("ویرایش مرز"),
    DRAW_FAULT("گسل"),
    DRAW_FOLD("چین‌خوردگی"),
    DRAW_ALTERATION("زون دگرسانی/کانه‌زایی"),
    MEASURE("اندازه‌گیری")
}

enum class HatchPattern(val titleFa: String) {
    SOLID("رنگ یکدست"),
    HORIZONTAL("خطوط افقی (شیل)"),
    BRICK("آجری (آهک/دولومیت)"),
    DOTS("نقطه‌چین (ماسه/کنگلومرا)"),
    CROSSES("به علاوه (آذرین)"),
    DIAGONAL("هاشور مورب (دگرگونی)"),
    CROSS_HATCH("هاشور متقاطع (دگرسانی/کانه‌زایی)")
}

enum class StructureKind(val titleFa: String) {
    NORMAL_FAULT("گسل عادی"),
    REVERSE_FAULT("گسل معکوس/راندگی"),
    STRIKE_SLIP_FAULT("گسل امتدادلغز"),
    ANTICLINE("تاق‌دیس (چین محدب)"),
    SYNCLINE("ناودیس (چین مقعر)"),
    ALTERATION_ZONE("زون دگرسانی"),
    MINERALIZATION_ZONE("زون کانه‌زایی")
}

enum class GeoCatalogCategory(val titleFa: String) {
    IGNEOUS("سنگ‌های آذرین"),
    SEDIMENTARY("سنگ‌های رسوبی"),
    METAMORPHIC("سنگ‌های دگرگونی"),
    MINERAL("کانی‌ها"),
    TEXTURE("بافت‌های سنگ‌شناسی"),
    SYMBOL("علائم قراردادی")
}

data class GeoPoint2D(
    val x: Float,
    val y: Float
)

data class GeoLayerItem(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val rockTypeName: String,
    val colorHex: Long,
    val hatchPattern: HatchPattern = HatchPattern.SOLID,
    val thicknessMeters: Float = 25f,
    val topDepthMeters: Float = 0f,
    val dipAngleDeg: Float = 15f,
    val strikeAzimuthDeg: Float = 90f,
    val isVisible: Boolean = true,
    val orderIndex: Int = 0,
    val points: List<GeoPoint2D> = emptyList(),
    val notes: String = ""
)

data class GeoStructureItem(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val kind: StructureKind,
    val colorHex: Long,
    val dipAngleDeg: Float = 65f,
    val points: List<GeoPoint2D> = emptyList(),
    val isVisible: Boolean = true
)

data class LithologyInterval(
    val id: String = UUID.randomUUID().toString(),
    val fromDepthM: Float,
    val toDepthM: Float,
    val rockName: String,
    val colorHex: Long,
    val hatchPattern: HatchPattern = HatchPattern.SOLID,
    val description: String = ""
)

data class AssaySample(
    val id: String = UUID.randomUUID().toString(),
    val sampleCode: String,
    val fromDepthM: Float,
    val toDepthM: Float,
    val elementName: String,
    val gradeValue: Float
)

data class BoreholeData(
    val id: String = UUID.randomUUID().toString(),
    val projectId: Long,
    val boreholeCode: String,
    val eastingX: Double,
    val northingY: Double,
    val elevationZ: Double,
    val totalDepthM: Float,
    val inclinationDeg: Float,
    val azimuthDeg: Float,
    val intervals: List<LithologyInterval> = emptyList(),
    val samples: List<AssaySample> = emptyList()
)

data class SectionSnapshot(
    val layers: List<GeoLayerItem>,
    val structures: List<GeoStructureItem>
)

enum class MapFeatureType(val titleFa: String) {
    POINT("نقطه"),
    POLYLINE("خط / مسیر"),
    POLYGON("چندضلعی"),
    TRACK("ترک GPS")
}

data class LatLonPoint(
    val lat: Double,
    val lon: Double
)

data class FieldMapFeature(
    val id: String = UUID.randomUUID().toString(),
    val projectId: Long,
    val name: String,
    val type: MapFeatureType,
    val colorHex: Long,
    val coordinates: List<LatLonPoint>,
    val notes: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val photoPaths: List<String> = emptyList()
)

object GeoJsonCodec {
    fun encodePoints(points: List<GeoPoint2D>): String {
        val arr = JSONArray()
        points.forEach {
            arr.put(JSONObject().apply {
                put("x", it.x.toDouble())
                put("y", it.y.toDouble())
            })
        }
        return arr.toString()
    }

    fun decodePoints(raw: String): List<GeoPoint2D> {
        if (raw.isBlank()) return emptyList()
        val arr = JSONArray(raw)
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                add(GeoPoint2D(o.getDouble("x").toFloat(), o.getDouble("y").toFloat()))
            }
        }
    }

    fun encodeIntervals(list: List<LithologyInterval>): String {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().apply {
                put("id", it.id)
                put("from", it.fromDepthM.toDouble())
                put("to", it.toDepthM.toDouble())
                put("rock", it.rockName)
                put("color", it.colorHex)
                put("hatch", it.hatchPattern.name)
                put("desc", it.description)
            })
        }
        return arr.toString()
    }

    fun decodeIntervals(raw: String): List<LithologyInterval> {
        if (raw.isBlank()) return emptyList()
        val arr = JSONArray(raw)
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                add(
                    LithologyInterval(
                        id = o.optString("id", UUID.randomUUID().toString()),
                        fromDepthM = o.getDouble("from").toFloat(),
                        toDepthM = o.getDouble("to").toFloat(),
                        rockName = o.getString("rock"),
                        colorHex = o.getLong("color"),
                        hatchPattern = runCatching {
                            HatchPattern.valueOf(o.optString("hatch", "SOLID"))
                        }.getOrDefault(HatchPattern.SOLID),
                        description = o.optString("desc", "")
                    )
                )
            }
        }
    }

    fun encodeSamples(list: List<AssaySample>): String {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().apply {
                put("id", it.id)
                put("code", it.sampleCode)
                put("from", it.fromDepthM.toDouble())
                put("to", it.toDepthM.toDouble())
                put("elem", it.elementName)
                put("grade", it.gradeValue.toDouble())
            })
        }
        return arr.toString()
    }

    fun decodeSamples(raw: String): List<AssaySample> {
        if (raw.isBlank()) return emptyList()
        val arr = JSONArray(raw)
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                add(
                    AssaySample(
                        id = o.optString("id", UUID.randomUUID().toString()),
                        sampleCode = o.getString("code"),
                        fromDepthM = o.getDouble("from").toFloat(),
                        toDepthM = o.getDouble("to").toFloat(),
                        elementName = o.getString("elem"),
                        gradeValue = o.getDouble("grade").toFloat()
                    )
                )
            }
        }
    }

    fun encodeLatLonPoints(points: List<LatLonPoint>): String {
        val arr = JSONArray()
        points.forEach {
            arr.put(JSONObject().apply {
                put("lat", it.lat)
                put("lon", it.lon)
            })
        }
        return arr.toString()
    }

    fun decodeLatLonPoints(raw: String): List<LatLonPoint> {
        if (raw.isBlank()) return emptyList()
        val arr = JSONArray(raw)
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                add(LatLonPoint(o.getDouble("lat"), o.getDouble("lon")))
            }
        }
    }

    fun encodeStringList(items: List<String>): String {
        val arr = JSONArray()
        items.forEach { arr.put(it) }
        return arr.toString()
    }

    fun decodeStringList(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i, "")
                    if (v.isNotBlank()) add(v)
                }
            }
        }.getOrDefault(emptyList())
    }
}
