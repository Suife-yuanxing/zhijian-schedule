package com.zhijian.schedule.feature.importer.qr

import com.zhijian.schedule.core.data.db.CourseEntity
import com.zhijian.schedule.core.data.db.SectionTimeEntity
import com.zhijian.schedule.core.data.db.TimetableEntity
import com.zhijian.schedule.core.jw.JwMeta
import com.zhijian.schedule.core.jw.SectionTimeDraft
import com.zhijian.schedule.core.jw.SectionTimes
import com.zhijian.schedule.core.model.CourseDraft
import com.zhijian.schedule.core.model.LEGACY_QR_HINT
import com.zhijian.schedule.core.repository.TimetableMetaPlan
import com.zhijian.schedule.core.util.TimeUtils
import com.zhijian.schedule.core.util.WeekMask
import com.zhijian.schedule.feature.importer.parsers.ParseResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * 课程分享二维码的载荷编解码。
 *
 * ## 版本
 * - `ZJKB2:`：gzip(JSON 对象)。除课程外还带学期元数据（学期名 / 第 1 周日期 / 总周数）、
 *   完整作息与课程颜色 / 类型 / 备注。接收方不用再拿自己建表当天的默认值去套别人的课表。
 * - `ZJKB1:`：gzip(JSON 数组)。旧版只传课程 7 元组，仍然兼容；缺少的学期与作息沿用本机值。
 *
 * 每门课编码为 [课名, 教师, 教室, 星期, 起始节, 结束节, 周次掩码, 颜色, 类型, 备注]，
 * 前 7 项与旧版一致，所以两种格式共用同一套课程映射。
 */
object QrPayload {
    /** QR version 40 / 纠错 L 的二进制容量上限（字节） */
    const val MAX_QR_BYTES = 2953

    private const val PREFIX_V1 = "ZJKB1:"
    private const val PREFIX_V2 = "ZJKB2:"
    private val PREFIX_V1_BYTES = PREFIX_V1.toByteArray(Charsets.US_ASCII)
    private val PREFIX_V2_BYTES = PREFIX_V2.toByteArray(Charsets.US_ASCII)
    private const val META_FIELDS = 3
    private const val META_WEEKS_INDEX = 2
    private const val COURSE_BASE_FIELDS = 7
    private const val COURSE_COLOR_INDEX = 7
    private const val COURSE_TYPE_INDEX = 8
    private const val COURSE_NOTE_INDEX = 9

    fun encode(
        timetable: TimetableEntity,
        sections: List<SectionTimeEntity>,
        courses: List<CourseEntity>,
    ): ByteArray {
        val root =
            buildJsonObject {
                put(
                    "m",
                    buildJsonArray {
                        add(JsonPrimitive(timetable.semester))
                        add(JsonPrimitive(timetable.startDate))
                        add(JsonPrimitive(timetable.totalWeeks))
                    },
                )
                put(
                    "s",
                    buildJsonArray {
                        sections.sortedBy { it.sectionNo }.forEach { section ->
                            add(
                                buildJsonArray {
                                    add(JsonPrimitive(section.sectionNo))
                                    add(JsonPrimitive(section.startTime))
                                    add(JsonPrimitive(section.endTime))
                                },
                            )
                        }
                    },
                )
                put(
                    "c",
                    buildJsonArray {
                        courses.forEach { course ->
                            add(
                                buildJsonArray {
                                    add(JsonPrimitive(course.name))
                                    add(JsonPrimitive(course.teacher))
                                    add(JsonPrimitive(course.room))
                                    add(JsonPrimitive(course.dayOfWeek))
                                    add(JsonPrimitive(course.startSection))
                                    add(JsonPrimitive(course.endSection))
                                    add(JsonPrimitive(course.weekMask))
                                    add(JsonPrimitive(course.color))
                                    add(JsonPrimitive(course.courseType))
                                    add(JsonPrimitive(course.note))
                                },
                            )
                        }
                    },
                )
            }
        val text = Json.encodeToString(JsonObject.serializer(), root)
        return PREFIX_V2_BYTES + gzip(text.toByteArray(Charsets.UTF_8))
    }

    /**
     * @param totalWeeks 接收方当前课表的总周数；旧版分享码没带总周数，坏掩码只能回落到它
     */
    fun decode(
        raw: ByteArray,
        totalWeeks: Int,
    ): ParseResult =
        when (val payload = readPayload(raw)) {
            is Payload.V1 -> buildResult(payload.root, totalWeeks)
            is Payload.V2 -> buildV2Result(payload.root, totalWeeks)
            is Payload.Broken -> ParseResult.error(payload.message)
        }

    /** 解码中间结果：按版本区分数组根与对象根，失败时带着给用户看的原因 */
    private sealed interface Payload {
        data class V1(
            val root: JsonArray,
        ) : Payload

        data class V2(
            val root: JsonObject,
        ) : Payload

        data class Broken(
            val message: String,
        ) : Payload
    }

    /** 校验前缀 → 解压 → 解析 JSON；旧版是数组，新版是对象 */
    private fun readPayload(raw: ByteArray): Payload {
        val version =
            when {
                raw.startsWith(PREFIX_V2_BYTES) -> 2
                raw.startsWith(PREFIX_V1_BYTES) -> 1
                else -> return Payload.Broken("这不是「纸间课表」的课程分享码")
            }
        val prefixSize = if (version == 2) PREFIX_V2_BYTES.size else PREFIX_V1_BYTES.size
        val text =
            runCatching { gunzip(raw, prefixSize).toString(Charsets.UTF_8) }.getOrNull()
                ?: return Payload.Broken("分享码数据不完整，请对准二维码重试")
        val element = runCatching { Json.parseToJsonElement(text) }.getOrNull()
        return when {
            element == null -> Payload.Broken("分享码内容无法识别")
            version == 2 ->
                (element as? JsonObject)?.let { Payload.V2(it) } ?: Payload.Broken("分享码内容无法识别")
            else -> (element as? JsonArray)?.let { Payload.V1(it) } ?: Payload.Broken("分享码内容无法识别")
        }
    }

    private fun ByteArray.startsWith(prefix: ByteArray): Boolean =
        size > prefix.size && copyOfRange(0, prefix.size).contentEquals(prefix)

    private fun buildResult(
        root: JsonArray,
        totalWeeks: Int,
    ): ParseResult {
        val (drafts, skipped) = collectDrafts(root, totalWeeks)
        if (drafts.isEmpty()) return ParseResult(emptyList(), skipped, listOf("分享码里没有可用的课程"))
        return ParseResult(drafts, skipped, listOf(LEGACY_QR_HINT))
    }

    private fun buildV2Result(
        root: JsonObject,
        localWeeks: Int,
    ): ParseResult {
        val courses = root["c"] as? JsonArray ?: return ParseResult.error("分享码内容无法识别")
        val meta = parseMeta(root["m"] as? JsonArray)
        val weeks = meta?.totalWeeks?.takeIf { it > 0 } ?: localWeeks
        val (drafts, skipped) = collectDrafts(courses, weeks)
        if (drafts.isEmpty()) return ParseResult(emptyList(), skipped, listOf("分享码里没有可用的课程"))
        return ParseResult(
            drafts = drafts,
            skipped = skipped,
            sectionTimes = parseSections(root["s"] as? JsonArray),
            meta = meta,
        )
    }

    private fun collectDrafts(
        root: JsonArray,
        totalWeeks: Int,
    ): Pair<List<CourseDraft>, Int> {
        val drafts = mutableListOf<CourseDraft>()
        var skipped = 0
        root.forEach { element ->
            val draft = (element as? JsonArray)?.let { mapCourse(it, totalWeeks) }
            if (draft != null) drafts += draft else skipped++
        }
        return drafts to skipped
    }

    /** 学期元数据：字段各自校验，坏的字段忽略而不是让整张分享码失败 */
    private fun parseMeta(arr: JsonArray?): JwMeta? {
        if (arr == null || arr.size < META_FIELDS) return null
        val semester = strAt(arr, 0).trim()
        val startDate = strAt(arr, 1).trim().takeIf { TimeUtils.parseDate(it) != null }.orEmpty()
        val weeks = intAt(arr, META_WEEKS_INDEX)?.takeIf { it in 1..TimetableMetaPlan.MAX_WEEKS } ?: 0
        if (semester.isEmpty() && startDate.isEmpty() && weeks == 0) return null
        return JwMeta(semester = semester, startDate = startDate, totalWeeks = weeks)
    }

    /** 作息：只收合法、时间不倒挂的小节，按小节号去重排序 */
    private fun parseSections(arr: JsonArray?): List<SectionTimeDraft> {
        if (arr == null) return emptyList()
        val out = mutableListOf<SectionTimeDraft>()
        arr.forEach { element ->
            val row = element as? JsonArray ?: return@forEach
            val no = intAt(row, 0)?.takeIf { it in 1..SectionTimes.MAX_SECTIONS } ?: return@forEach
            val start = strAt(row, 1).trim()
            val end = strAt(row, 2).trim()
            val startTime = TimeUtils.parseTime(start) ?: return@forEach
            val endTime = TimeUtils.parseTime(end) ?: return@forEach
            if (startTime.isBefore(endTime)) out += SectionTimeDraft(no, start, end)
        }
        return out.distinctBy { it.sectionNo }.sortedBy { it.sectionNo }
    }

    private fun mapCourse(
        arr: JsonArray,
        totalWeeks: Int,
    ): CourseDraft? {
        if (arr.size < COURSE_BASE_FIELDS) return null
        val name = strAt(arr, 0).takeIf { it.isNotBlank() }
        val day = intAt(arr, 3)
        val start = intAt(arr, 4)
        // 名 / 星期 / 起始节任一缺失即丢弃整条
        if (name == null || day == null || start == null) return null
        val end = intAt(arr, 5) ?: start
        val mask = strAt(arr, 6).takeIf { it.isNotEmpty() && it.all { ch -> ch == '0' || ch == '1' } }
        return CourseDraft(
            name = name,
            teacher = strAt(arr, 1),
            room = strAt(arr, 2),
            dayOfWeek = day.coerceIn(1, 7),
            startSection = start.coerceIn(1, SectionTimes.MAX_SECTIONS),
            endSection = end.coerceIn(1, SectionTimes.MAX_SECTIONS),
            weekMask = mask ?: WeekMask.of(totalWeeks),
            color = intAt(arr, COURSE_COLOR_INDEX) ?: 0,
            courseType = intAt(arr, COURSE_TYPE_INDEX) ?: 0,
            note = strAt(arr, COURSE_NOTE_INDEX),
        )
    }

    private fun strAt(
        arr: JsonArray,
        index: Int,
    ): String = (arr.getOrNull(index) as? JsonPrimitive)?.contentOrNull.orEmpty()

    private fun intAt(
        arr: JsonArray,
        index: Int,
    ): Int? = (arr.getOrNull(index) as? JsonPrimitive)?.intOrNull

    private fun gzip(bytes: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(bytes) }
        return out.toByteArray()
    }

    private fun gunzip(
        raw: ByteArray,
        offset: Int,
    ): ByteArray = GZIPInputStream(ByteArrayInputStream(raw, offset, raw.size - offset)).use { it.readBytes() }
}
