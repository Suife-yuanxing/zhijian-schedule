package com.zhijian.schedule.feature.importer.qr

import com.zhijian.schedule.core.data.db.CourseEntity
import com.zhijian.schedule.core.data.db.SectionTimeEntity
import com.zhijian.schedule.core.data.db.TimetableEntity
import com.zhijian.schedule.core.jw.SectionTimeDraft
import com.zhijian.schedule.core.repository.SectionTimePlan
import com.zhijian.schedule.core.repository.TimetableMetaPlan
import com.zhijian.schedule.core.util.WeekMask
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

class QrPayloadTest {
    private val senderTimetable =
        TimetableEntity(
            name = "我的课表",
            semester = "2026-2027学年第一学期",
            startDate = "2026-08-31",
            totalWeeks = 20,
        )

    private fun course(
        name: String,
        teacher: String = "",
        room: String = "",
        day: Int = 1,
        start: Int = 1,
        end: Int = 2,
        mask: String = "1".repeat(20),
        color: Int = 0,
        courseType: Int = 0,
        note: String = "",
    ) = CourseEntity(
        tableId = 1,
        name = name,
        teacher = teacher,
        room = room,
        dayOfWeek = day,
        startSection = start,
        endSection = end,
        weekMask = mask,
        color = color,
        courseType = courseType,
        note = note,
    )

    private fun section(
        no: Int,
        start: String,
        end: String,
    ) = SectionTimeEntity(
        modeId = 1,
        sectionNo = no,
        periodNo = (no - 1) / 2 + 1,
        session = if (no <= 4) "AM" else "PM",
        startTime = start,
        endTime = end,
    )

    private fun encode(
        courses: List<CourseEntity>,
        timetable: TimetableEntity = senderTimetable,
        sections: List<SectionTimeEntity> = defaultSections(),
    ): ByteArray = QrPayload.encode(timetable, sections, courses)

    private fun defaultSections(): List<SectionTimeEntity> =
        listOf(
            section(1, "08:20", "09:05"),
            section(2, "09:10", "09:55"),
            section(3, "10:10", "10:55"),
            section(4, "11:00", "11:45"),
        )

    /** 按旧版 ZJKB1 格式造一份载荷，确认升级后仍能读旧二维码 */
    private fun legacyPayload(courses: List<CourseEntity>): ByteArray {
        val array =
            buildJsonArray {
                courses.forEach { c ->
                    add(
                        buildJsonArray {
                            add(JsonPrimitive(c.name))
                            add(JsonPrimitive(c.teacher))
                            add(JsonPrimitive(c.room))
                            add(JsonPrimitive(c.dayOfWeek))
                            add(JsonPrimitive(c.startSection))
                            add(JsonPrimitive(c.endSection))
                            add(JsonPrimitive(c.weekMask))
                        },
                    )
                }
            }
        val text = Json.encodeToString(JsonArray.serializer(), array)
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(text.toByteArray(Charsets.UTF_8)) }
        return "ZJKB1:".toByteArray(Charsets.US_ASCII) + out.toByteArray()
    }

    @Test
    fun `encode 后 decode 保留课程字段`() {
        val courses =
            listOf(
                course(
                    name = "包装材料与检测",
                    teacher = "王老师",
                    room = "6A308",
                    day = 1,
                    start = 1,
                    end = 4,
                    mask = "11001100110011001100",
                ),
                course(name = "毛泽东思想概论", room = "1-201", day = 2, start = 3, end = 4),
                course(
                    name = "数字媒体技术",
                    teacher = "李四",
                    room = "实验楼305",
                    day = 5,
                    start = 5,
                    end = 8,
                    mask = "10101010101010101010",
                ),
            )
        val result = QrPayload.decode(encode(courses), totalWeeks = 20)
        assertEquals(3, result.drafts.size)
        val first = result.drafts[0]
        assertEquals("包装材料与检测", first.name)
        assertEquals("王老师", first.teacher)
        assertEquals("6A308", first.room)
        assertEquals(1, first.dayOfWeek)
        assertEquals(1, first.startSection)
        assertEquals(4, first.endSection)
        assertEquals("11001100110011001100", first.weekMask)
        // 教师为空时不写字段，解码回落为空串
        assertEquals("", result.drafts[1].teacher)
        assertEquals("1-201", result.drafts[1].room)
        assertEquals("10101010101010101010", result.drafts[2].weekMask)
    }

    @Test
    fun `新版载荷携带学期作息与课程扩展字段`() {
        val timetable = senderTimetable.copy(semester = "2026-2027学年第一学期", startDate = "2026-08-31")
        val sections =
            listOf(
                section(1, "08:00", "08:45"),
                section(2, "08:50", "09:35"),
            )
        val painted =
            course(
                name = "包装设计表达",
                day = 2,
                start = 1,
                end = 2,
                color = 0xFF336699.toInt(),
                courseType = 1,
                note = "带颜料",
            )
        val result = QrPayload.decode(QrPayload.encode(timetable, sections, listOf(painted)), totalWeeks = 18)
        assertEquals("2026-2027学年第一学期", result.meta?.semester)
        assertEquals("2026-08-31", result.meta?.startDate)
        assertEquals(20, result.meta?.totalWeeks)
        assertEquals(
            listOf(SectionTimeDraft(1, "08:00", "08:45"), SectionTimeDraft(2, "08:50", "09:35")),
            result.sectionTimes,
        )
        val draft = result.drafts.single()
        assertEquals(painted.color, draft.color)
        assertEquals(1, draft.courseType)
        assertEquals("带颜料", draft.note)
        // 掩码长度跟着分享方的总周数走，不按接收方的 18 周截断
        assertEquals(20, draft.weekMask.length)
    }

    @Test
    fun `新版载荷可把本机的学期与作息改成分享方的值`() {
        val decoded =
            QrPayload.decode(
                encode(
                    courses = listOf(course(name = "包装设计表达")),
                    timetable = senderTimetable.copy(totalWeeks = 18, startDate = "2026-08-31"),
                    sections =
                        listOf(
                            section(1, "08:00", "08:45"),
                            section(2, "08:50", "09:35"),
                        ),
                ),
                totalWeeks = 20,
            )
        val local =
            TimetableEntity(
                id = 1,
                name = "我的课表",
                semester = "春季学期",
                startDate = "2026-12-21",
                totalWeeks = 20,
            )
        val planned = TimetableMetaPlan.apply(local, decoded.meta!!)
        assertEquals("2026-2027学年第一学期", planned.semester)
        assertEquals("2026-08-31", planned.startDate)
        assertEquals(18, planned.totalWeeks)
        val current = listOf(section(1, "08:20", "09:05"), section(2, "09:10", "09:55"))
        val updated = SectionTimePlan.plan(current, decoded.sectionTimes, neededEndSection = 2)
        assertEquals(listOf("08:00", "08:50"), updated?.map { it.startTime })
        assertEquals(listOf("08:45", "09:35"), updated?.map { it.endTime })
    }

    @Test
    fun `旧版分享码仍可解码但会说明沿用了本机课表信息`() {
        val result = QrPayload.decode(legacyPayload(listOf(course(name = "旧版课"))), totalWeeks = 20)
        assertEquals(listOf("旧版课"), result.drafts.map { it.name })
        assertNull(result.meta)
        assertTrue(result.sectionTimes.isEmpty())
        assertTrue(result.warnings.any { it.contains("旧版本") && it.contains("沿用本机") })
    }

    @Test
    fun `坏掉的学期日期与作息会被忽略而不是污染课表`() {
        val bad =
            senderTimetable.copy(
                startDate = "2026-99-99",
                totalWeeks = 20,
            )
        val badSection = section(1, "25:00", "26:00")
        val result = QrPayload.decode(encode(listOf(course(name = "测试课")), bad, listOf(badSection)), totalWeeks = 20)
        assertEquals("2026-2027学年第一学期", result.meta?.semester)
        assertEquals("", result.meta?.startDate)
        assertEquals(20, result.meta?.totalWeeks)
        assertTrue(result.sectionTimes.isEmpty())
    }

    @Test
    fun `非本应用二维码给出明确提示`() {
        val result = QrPayload.decode("https://example.com/anything".toByteArray(), totalWeeks = 20)
        assertTrue(result.drafts.isEmpty())
        assertTrue(result.warnings.first().contains("分享码"))
    }

    @Test
    fun `前缀正确但数据损坏时提示重试`() {
        val encoded = encode(listOf(course(name = "测试课")))
        val truncated = encoded.copyOf(encoded.size - 6)
        val result = QrPayload.decode(truncated, totalWeeks = 20)
        assertTrue(result.drafts.isEmpty())
        assertTrue(result.warnings.first().contains("不完整"))
    }

    @Test
    fun `周次掩码不合法时退化为全周`() {
        val encoded = encode(listOf(course(name = "坏掩码课", mask = "abc")))
        val result = QrPayload.decode(encoded, totalWeeks = 20)
        assertEquals(1, result.drafts.size)
        assertEquals(WeekMask.of(20), result.drafts[0].weekMask)
    }

    @Test
    fun `四十门课的密集课表仍装得进单张二维码`() {
        val bases =
            listOf(
                "数字媒体技术基础",
                "包装材料与检测",
                "包装插画设计",
                "毛泽东思想概论",
                "习近平新时代思想",
                "劳动教育实践",
                "大学英语听说写",
                "高等数学A",
                "计算机程序设计",
                "体育选项羽毛球",
            )
        val dense =
            (0 until 40).map { i ->
                course(
                    name = bases[i % bases.size] + ('A' + i / bases.size),
                    teacher = "王老师李四".take(2 + i % 3),
                    room = if (i % 2 == 0) "6A30$i" else "实验楼4-0$i",
                    day = 1 + i % 5,
                    start = 1 + (i % 6) * 2,
                    end = 2 + (i % 6) * 2,
                    mask =
                        when (i % 3) {
                            0 -> "1".repeat(20)
                            1 -> "10".repeat(10)
                            else -> "110".repeat(7).take(20)
                        },
                )
            }
        val payload = encode(dense)
        assertTrue("载荷 ${payload.size} 字节，超出单张二维码容量 ${QrPayload.MAX_QR_BYTES}", payload.size <= QrPayload.MAX_QR_BYTES)
        // 解码侧同样完整
        val result = QrPayload.decode(payload, totalWeeks = 20)
        assertEquals(40, result.drafts.size)
    }
}
