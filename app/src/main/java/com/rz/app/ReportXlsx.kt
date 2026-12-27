package com.rz.app

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

// نویسنده‌ی xlsx چندبرگه (بدون هیچ کتابخانه‌ی اضافه) + ساخت گزارش Rz.
// سلول‌ها: متن، عدد یا فرمول (همراه با مقدار محاسبه‌شده تا در نمایشگرهای بدون محاسبه هم درست دیده شود).

sealed class XCell
class XS(val v: String, val s: Int = 0) : XCell()
class XN(val v: Double, val s: Int = 0) : XCell()
class XF(val f: String, val cached: Any, val s: Int = 0) : XCell()

// شناسه‌ی سبک‌ها (cellXfs)
object Sty {
    const val DEF = 0
    const val HEAD = 1
    const val CENTER = 2
    const val INT = 3
    const val PCT = 4
    const val TITLE = 5
    const val SUB = 6
    const val KLABEL = 7
    const val KVAL = 8
    const val WRAP = 9
    const val DEC = 10
    const val NOTE = 11
    const val NAME = 12
}

// قانون قالب‌بندی شرطی: eq (برابر متن)، lt (کمتر از عدد)، between (بین دو عدد)
class XCond(val sqref: String, val kind: String, val a: String, val b: String, val dxf: Int)

class XChart(
    val kind: String,            // "pie" یا "bar"
    val title: String,
    val seriesName: String,
    val catRef: String,
    val valRef: String,
    val cats: List<String>,
    val vals: List<Double>,
    val colors: List<String>,
    val fromCol: Int, val fromRow: Int, val toCol: Int, val toRow: Int
)

class XSheet(val name: String) {
    val rows = ArrayList<List<XCell?>>()
    var widths: List<Double> = emptyList()
    var freezeRows = 0
    var filter: String? = null
    val merges = ArrayList<String>()
    val conds = ArrayList<XCond>()
    val charts = ArrayList<XChart>()
    val heights = HashMap<Int, Double>()
    fun add(vararg cells: XCell?): Int {
        rows.add(cells.toList())
        return rows.size
    }
    fun blank(): Int {
        rows.add(emptyList())
        return rows.size
    }
}

private fun clean(s: String): String {
    val sb = StringBuilder()
    for (ch in s) {
        val c = ch.code
        if (c == 9 || c == 10 || c == 13 || c >= 32) {
            if (c !in 0xD800..0xDFFF && c != 0xFFFE && c != 0xFFFF) sb.append(ch) else sb.append(ch)
        }
    }
    return sb.toString()
}

private fun esc(s: String): String =
    clean(s).replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

fun colName(i: Int): String {
    var n = i
    val sb = StringBuilder()
    do {
        sb.insert(0, ('A' + n % 26))
        n = n / 26 - 1
    } while (n >= 0)
    return sb.toString()
}

private fun num(v: Double): String = if (v == Math.floor(v) && Math.abs(v) < 1e15) v.toLong().toString() else v.toString()

private fun cellXml(ref: String, c: XCell): String = when (c) {
    is XS -> "<c r=\"$ref\" t=\"inlineStr\" s=\"${c.s}\"><is><t xml:space=\"preserve\">${esc(c.v)}</t></is></c>"
    is XN -> "<c r=\"$ref\" s=\"${c.s}\"><v>${num(c.v)}</v></c>"
    is XF -> {
        val cv = c.cached
        if (cv is Number) "<c r=\"$ref\" s=\"${c.s}\"><f>${esc(c.f)}</f><v>${num(cv.toDouble())}</v></c>"
        else "<c r=\"$ref\" s=\"${c.s}\" t=\"str\"><f>${esc(c.f)}</f><v>${esc(cv.toString())}</v></c>"
    }
}

private fun sheetXml(sh: XSheet, selected: Boolean, hasDrawing: Boolean): String {
    val sb = StringBuilder()
    sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
    sb.append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">")
    sb.append("<sheetPr><pageSetUpPr fitToPage=\"1\"/></sheetPr>")
    sb.append("<sheetViews><sheetView rightToLeft=\"1\" workbookViewId=\"0\"${if (selected) " tabSelected=\"1\"" else ""}>")
    if (sh.freezeRows > 0) {
        sb.append("<pane ySplit=\"${sh.freezeRows}\" topLeftCell=\"A${sh.freezeRows + 1}\" activePane=\"bottomLeft\" state=\"frozen\"/>")
        sb.append("<selection pane=\"bottomLeft\" activeCell=\"A${sh.freezeRows + 1}\" sqref=\"A${sh.freezeRows + 1}\"/>")
    }
    sb.append("</sheetView></sheetViews>")
    sb.append("<sheetFormatPr defaultRowHeight=\"18\"/>")
    if (sh.widths.isNotEmpty()) {
        sb.append("<cols>")
        for ((i, w) in sh.widths.withIndex()) sb.append("<col min=\"${i + 1}\" max=\"${i + 1}\" width=\"$w\" customWidth=\"1\"/>")
        sb.append("</cols>")
    }
    sb.append("<sheetData>")
    for ((ri, row) in sh.rows.withIndex()) {
        val r = ri + 1
        val h = sh.heights[r]
        sb.append("<row r=\"$r\"${if (h != null) " ht=\"$h\" customHeight=\"1\"" else ""}>")
        for ((ci, c) in row.withIndex()) {
            if (c != null) sb.append(cellXml(colName(ci) + r, c))
        }
        sb.append("</row>")
    }
    sb.append("</sheetData>")
    if (sh.filter != null) sb.append("<autoFilter ref=\"${sh.filter}\"/>")
    if (sh.merges.isNotEmpty()) {
        sb.append("<mergeCells count=\"${sh.merges.size}\">")
        for (m in sh.merges) sb.append("<mergeCell ref=\"$m\"/>")
        sb.append("</mergeCells>")
    }
    var prio = 1
    for (c in sh.conds) {
        sb.append("<conditionalFormatting sqref=\"${c.sqref}\">")
        when (c.kind) {
            "eq" -> sb.append("<cfRule type=\"cellIs\" dxfId=\"${c.dxf}\" priority=\"${prio++}\" operator=\"equal\"><formula>\"${esc(c.a)}\"</formula></cfRule>")
            "lt" -> sb.append("<cfRule type=\"cellIs\" dxfId=\"${c.dxf}\" priority=\"${prio++}\" operator=\"lessThan\"><formula>${c.a}</formula></cfRule>")
            "between" -> sb.append("<cfRule type=\"cellIs\" dxfId=\"${c.dxf}\" priority=\"${prio++}\" operator=\"between\"><formula>${c.a}</formula><formula>${c.b}</formula></cfRule>")
        }
        sb.append("</conditionalFormatting>")
    }
    sb.append("<pageMargins left=\"0.5\" right=\"0.5\" top=\"0.6\" bottom=\"0.6\" header=\"0.3\" footer=\"0.3\"/>")
    sb.append("<pageSetup paperSize=\"9\" orientation=\"landscape\" fitToWidth=\"1\" fitToHeight=\"0\"/>")
    if (hasDrawing) sb.append("<drawing r:id=\"rId1\"/>")
    sb.append("</worksheet>")
    return sb.toString()
}

private const val NS_C = "http://schemas.openxmlformats.org/drawingml/2006/chart"
private const val NS_A = "http://schemas.openxmlformats.org/drawingml/2006/main"
private const val NS_R = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"

private fun chartXml(ch: XChart): String {
    val sb = StringBuilder()
    sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
    sb.append("<c:chartSpace xmlns:c=\"$NS_C\" xmlns:a=\"$NS_A\" xmlns:r=\"$NS_R\"><c:roundedCorners val=\"0\"/><c:chart>")
    sb.append("<c:title><c:tx><c:rich><a:bodyPr/><a:p><a:pPr><a:defRPr sz=\"1200\" b=\"1\"/></a:pPr><a:r><a:rPr lang=\"fa-IR\" sz=\"1200\" b=\"1\"/><a:t>${esc(ch.title)}</a:t></a:r></a:p></c:rich></c:tx><c:overlay val=\"0\"/></c:title>")
    sb.append("<c:autoTitleDeleted val=\"0\"/><c:plotArea><c:layout/>")
    val catCache = StringBuilder("<c:strCache><c:ptCount val=\"${ch.cats.size}\"/>")
    for ((i, c) in ch.cats.withIndex()) catCache.append("<c:pt idx=\"$i\"><c:v>${esc(c)}</c:v></c:pt>")
    catCache.append("</c:strCache>")
    val valCache = StringBuilder("<c:numCache><c:formatCode>General</c:formatCode><c:ptCount val=\"${ch.vals.size}\"/>")
    for ((i, v) in ch.vals.withIndex()) valCache.append("<c:pt idx=\"$i\"><c:v>${num(v)}</c:v></c:pt>")
    valCache.append("</c:numCache>")
    val dl = "<c:dLbls><c:showLegendKey val=\"0\"/><c:showVal val=\"1\"/><c:showCatName val=\"0\"/><c:showSerName val=\"0\"/><c:showPercent val=\"0\"/><c:showBubbleSize val=\"0\"/></c:dLbls>"
    val tail = "<c:cat><c:strRef><c:f>${esc(ch.catRef)}</c:f>$catCache</c:strRef></c:cat><c:val><c:numRef><c:f>${esc(ch.valRef)}</c:f>$valCache</c:numRef></c:val>"
    if (ch.kind == "pie") {
        sb.append("<c:pieChart><c:varyColors val=\"1\"/><c:ser><c:idx val=\"0\"/><c:order val=\"0\"/><c:tx><c:v>${esc(ch.seriesName)}</c:v></c:tx>")
        for ((i, col) in ch.colors.withIndex()) {
            sb.append("<c:dPt><c:idx val=\"$i\"/><c:bubble3D val=\"0\"/><c:spPr><a:solidFill><a:srgbClr val=\"$col\"/></a:solidFill></c:spPr></c:dPt>")
        }
        sb.append(dl).append(tail).append("</c:ser><c:firstSliceAng val=\"0\"/></c:pieChart>")
    } else {
        val col = ch.colors.firstOrNull() ?: "1769AA"
        sb.append("<c:barChart><c:barDir val=\"bar\"/><c:grouping val=\"clustered\"/><c:varyColors val=\"0\"/>")
        sb.append("<c:ser><c:idx val=\"0\"/><c:order val=\"0\"/><c:tx><c:v>${esc(ch.seriesName)}</c:v></c:tx>")
        sb.append("<c:spPr><a:solidFill><a:srgbClr val=\"$col\"/></a:solidFill></c:spPr><c:invertIfNegative val=\"0\"/>")
        sb.append(dl).append(tail).append("</c:ser><c:gapWidth val=\"60\"/><c:axId val=\"111\"/><c:axId val=\"112\"/></c:barChart>")
        sb.append("<c:catAx><c:axId val=\"111\"/><c:scaling><c:orientation val=\"maxMin\"/></c:scaling><c:delete val=\"0\"/><c:axPos val=\"r\"/>")
        sb.append("<c:numFmt formatCode=\"General\" sourceLinked=\"0\"/><c:majorTickMark val=\"none\"/><c:minorTickMark val=\"none\"/><c:tickLblPos val=\"nextTo\"/>")
        sb.append("<c:crossAx val=\"112\"/><c:crosses val=\"autoZero\"/><c:auto val=\"1\"/><c:lblAlgn val=\"ctr\"/><c:lblOffset val=\"100\"/><c:noMultiLvlLbl val=\"0\"/></c:catAx>")
        sb.append("<c:valAx><c:axId val=\"112\"/><c:scaling><c:orientation val=\"minMax\"/></c:scaling><c:delete val=\"0\"/><c:axPos val=\"t\"/><c:majorGridlines/>")
        sb.append("<c:numFmt formatCode=\"General\" sourceLinked=\"0\"/><c:majorTickMark val=\"none\"/><c:minorTickMark val=\"none\"/><c:tickLblPos val=\"nextTo\"/>")
        sb.append("<c:crossAx val=\"111\"/><c:crosses val=\"autoZero\"/><c:crossBetween val=\"between\"/></c:valAx>")
    }
    sb.append("</c:plotArea>")
    if (ch.kind == "pie") sb.append("<c:legend><c:legendPos val=\"b\"/><c:overlay val=\"0\"/></c:legend>")
    sb.append("<c:plotVisOnly val=\"1\"/><c:dispBlanksAs val=\"gap\"/></c:chart></c:chartSpace>")
    return sb.toString()
}

private fun drawingXml(charts: List<XChart>): String {
    val sb = StringBuilder()
    sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
    sb.append("<xdr:wsDr xmlns:xdr=\"http://schemas.openxmlformats.org/drawingml/2006/spreadsheetDrawing\" xmlns:a=\"$NS_A\" xmlns:r=\"$NS_R\" xmlns:c=\"$NS_C\">")
    for ((i, ch) in charts.withIndex()) {
        sb.append("<xdr:twoCellAnchor><xdr:from><xdr:col>${ch.fromCol}</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>${ch.fromRow}</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:from>")
        sb.append("<xdr:to><xdr:col>${ch.toCol}</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>${ch.toRow}</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:to>")
        sb.append("<xdr:graphicFrame macro=\"\"><xdr:nvGraphicFramePr><xdr:cNvPr id=\"${i + 2}\" name=\"Chart ${i + 1}\"/><xdr:cNvGraphicFramePr/></xdr:nvGraphicFramePr>")
        sb.append("<xdr:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"0\" cy=\"0\"/></xdr:xfrm><a:graphic><a:graphicData uri=\"$NS_C\"><c:chart r:id=\"rId${i + 1}\"/></a:graphicData></a:graphic></xdr:graphicFrame><xdr:clientData/></xdr:twoCellAnchor>")
    }
    sb.append("</xdr:wsDr>")
    return sb.toString()
}

private val STYLES = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
    "<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">" +
    "<fonts count=\"6\">" +
    "<font><sz val=\"11\"/><name val=\"Tahoma\"/></font>" +
    "<font><b/><sz val=\"11\"/><name val=\"Tahoma\"/></font>" +
    "<font><b/><sz val=\"16\"/><color rgb=\"FF1769AA\"/><name val=\"Tahoma\"/></font>" +
    "<font><sz val=\"10\"/><color rgb=\"FF697586\"/><name val=\"Tahoma\"/></font>" +
    "<font><b/><sz val=\"14\"/><name val=\"Tahoma\"/></font>" +
    "<font><i/><sz val=\"10\"/><color rgb=\"FF697586\"/><name val=\"Tahoma\"/></font>" +
    "</fonts>" +
    "<fills count=\"4\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill>" +
    "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFE3EEF8\"/><bgColor indexed=\"64\"/></patternFill></fill>" +
    "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFF0F2F5\"/><bgColor indexed=\"64\"/></patternFill></fill></fills>" +
    "<borders count=\"2\"><border><left/><right/><top/><bottom/><diagonal/></border>" +
    "<border><left style=\"thin\"><color rgb=\"FFE3E7EC\"/></left><right style=\"thin\"><color rgb=\"FFE3E7EC\"/></right>" +
    "<top style=\"thin\"><color rgb=\"FFE3E7EC\"/></top><bottom style=\"thin\"><color rgb=\"FFE3E7EC\"/></bottom><diagonal/></border></borders>" +
    "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>" +
    "<cellXfs count=\"13\">" +
    "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/>" +                                                              // 0 DEF
    "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"2\" borderId=\"1\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"center\" vertical=\"center\" wrapText=\"1\"/></xf>" +  // 1 HEAD
    "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"1\" xfId=\"0\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"center\" vertical=\"center\"/></xf>" +  // 2 CENTER
    "<xf numFmtId=\"3\" fontId=\"0\" fillId=\"0\" borderId=\"1\" xfId=\"0\" applyNumberFormat=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"center\" vertical=\"center\"/></xf>" + // 3 INT
    "<xf numFmtId=\"9\" fontId=\"0\" fillId=\"0\" borderId=\"1\" xfId=\"0\" applyNumberFormat=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"center\" vertical=\"center\"/></xf>" + // 4 PCT
    "<xf numFmtId=\"0\" fontId=\"2\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyFont=\"1\"/>" +                                              // 5 TITLE
    "<xf numFmtId=\"0\" fontId=\"3\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyFont=\"1\"/>" +                                              // 6 SUB
    "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"3\" borderId=\"1\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment vertical=\"center\"/></xf>" + // 7 KLABEL
    "<xf numFmtId=\"3\" fontId=\"4\" fillId=\"0\" borderId=\"1\" xfId=\"0\" applyNumberFormat=\"1\" applyFont=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"center\" vertical=\"center\"/></xf>" + // 8 KVAL
    "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"1\" xfId=\"0\" applyBorder=\"1\" applyAlignment=\"1\"><alignment vertical=\"center\" wrapText=\"1\"/></xf>" +  // 9 WRAP
    "<xf numFmtId=\"2\" fontId=\"0\" fillId=\"0\" borderId=\"1\" xfId=\"0\" applyNumberFormat=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"center\" vertical=\"center\"/></xf>" + // 10 DEC
    "<xf numFmtId=\"0\" fontId=\"5\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyFont=\"1\"/>" +                                              // 11 NOTE
    "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"1\" xfId=\"0\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"right\" vertical=\"center\" wrapText=\"1\" readingOrder=\"2\"/></xf>" + // 12 NAME
    "</cellXfs>" +
    "<cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles>" +
    "<dxfs count=\"3\">" +
    "<dxf><font><color rgb=\"FF8F2428\"/></font><fill><patternFill><bgColor rgb=\"FFFBE1E2\"/></patternFill></fill></dxf>" +   // 0 منقضی
    "<dxf><font><color rgb=\"FF7A5010\"/></font><fill><patternFill><bgColor rgb=\"FFFBEBD0\"/></patternFill></fill></dxf>" +   // 1 نزدیک
    "<dxf><font><color rgb=\"FF145C3E\"/></font><fill><patternFill><bgColor rgb=\"FFD9EFE5\"/></patternFill></fill></dxf>" +   // 2 سالم
    "</dxfs></styleSheet>"

fun writeXlsx(sheets: List<XSheet>): ByteArray {
    val bos = ByteArrayOutputStream()
    ZipOutputStream(bos).use { z ->
        fun put(name: String, text: String) {
            z.putNextEntry(ZipEntry(name))
            z.write(text.toByteArray(Charsets.UTF_8))
            z.closeEntry()
        }
        val ct = StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">")
        ct.append("<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/>")
        ct.append("<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>")
        ct.append("<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>")
        var chartNo = 0
        var drawNo = 0
        val wbSheets = StringBuilder()
        val wbRels = StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">")
        val names = StringBuilder()
        for ((i, sh) in sheets.withIndex()) {
            val n = i + 1
            ct.append("<Override PartName=\"/xl/worksheets/sheet$n.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>")
            wbSheets.append("<sheet name=\"${esc(sh.name)}\" sheetId=\"$n\" r:id=\"rId$n\"/>")
            wbRels.append("<Relationship Id=\"rId$n\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet$n.xml\"/>")
            if (sh.filter != null) {
                val rng = sh.filter!!.split(":").joinToString(":") { ref ->
                    val col = ref.takeWhile { it.isLetter() }
                    val row = ref.dropWhile { it.isLetter() }
                    "$" + col + "$" + row
                }
                names.append("<definedName name=\"_xlnm._FilterDatabase\" localSheetId=\"$i\" hidden=\"1\">'${esc(sh.name)}'!$rng</definedName>")
            }
            val hasDrawing = sh.charts.isNotEmpty()
            put("xl/worksheets/sheet$n.xml", sheetXml(sh, i == 0, hasDrawing))
            if (hasDrawing) {
                drawNo++
                put("xl/worksheets/_rels/sheet$n.xml.rels",
                    "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                        "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/drawing\" Target=\"../drawings/drawing$drawNo.xml\"/></Relationships>")
                put("xl/drawings/drawing$drawNo.xml", drawingXml(sh.charts))
                ct.append("<Override PartName=\"/xl/drawings/drawing$drawNo.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.drawing+xml\"/>")
                val dr = StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">")
                for ((ci, ch) in sh.charts.withIndex()) {
                    chartNo++
                    dr.append("<Relationship Id=\"rId${ci + 1}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/chart\" Target=\"../charts/chart$chartNo.xml\"/>")
                    put("xl/charts/chart$chartNo.xml", chartXml(ch))
                    ct.append("<Override PartName=\"/xl/charts/chart$chartNo.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.drawingml.chart+xml\"/>")
                }
                dr.append("</Relationships>")
                put("xl/drawings/_rels/drawing$drawNo.xml.rels", dr.toString())
            }
        }
        val sn = sheets.size
        wbRels.append("<Relationship Id=\"rId${sn + 1}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/></Relationships>")
        ct.append("</Types>")
        put("[Content_Types].xml", ct.toString())
        put("_rels/.rels", "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>")
        put("xl/workbook.xml",
            "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"$NS_R\">" +
                "<workbookPr/><sheets>$wbSheets</sheets>" + (if (names.isNotEmpty()) "<definedNames>$names</definedNames>" else "") +
                "<calcPr calcId=\"191029\" fullCalcOnLoad=\"1\"/></workbook>")
        put("xl/_rels/workbook.xml.rels", wbRels.toString())
        put("xl/styles.xml", STYLES)
    }
    return bos.toByteArray()
}

// ---------- گزارش Rz: هفت برگه ----------

const val SH_DASH = "داشبورد"
const val SH_INV = "موجودی"
const val SH_EXP = "گزارش انقضا"
const val SH_EXPIRED = "منقضی‌ها"
const val SH_NEAR = "نزدیک به انقضا"
const val SH_CATS = "دسته‌ها"
const val SH_HIST = "سابقه فعالیت"

private fun q(name: String): String = "'" + name + "'"

private fun header(vararg t: String): Array<XCell> = Array(t.size) { XS(t[it], Sty.HEAD) }

private fun statusCond(sqref: String): List<XCond> = listOf(
    XCond(sqref, "eq", statusName(ST_EXPIRED), "", 0),
    XCond(sqref, "eq", statusName(ST_NEAR), "", 1),
    XCond(sqref, "eq", statusName(ST_OK), "", 2)
)

fun buildReportWorkbook(d: ReportData): ByteArray {
    val n = d.rows.size
    val inv = q(SH_INV)

    // ----- ۲. موجودی (اول ساخته می‌شود چون بقیه به آن ارجاع می‌دهند) -----
    val sInv = XSheet(SH_INV)
    sInv.widths = listOf(34.0, 18.0, 14.0, 20.0, 10.0, 16.0, 12.0, 16.0)
    sInv.freezeRows = 1
    sInv.add(*header("نام کالا", "بارکد", "دسته‌ی اصلی", "زیردسته", "تعداد", "تاریخ انقضا (شمسی)", "روز مانده", "وضعیت"))
    for (r in d.rows) {
        sInv.add(
            XS(r.name, Sty.NAME), XS(r.barcode, Sty.CENTER), XS(r.main, Sty.CENTER), XS(r.sub, Sty.CENTER),
            XN(r.qty.toDouble(), Sty.INT), XS(r.date, Sty.CENTER), XN(r.days.toDouble(), Sty.INT), XS(statusName(r.status), Sty.CENTER)
        )
    }
    sInv.filter = "A1:H${n + 1}"
    val last = maxOf(n + 1, 2)
    sInv.conds.addAll(statusCond("H2:H${last + 500}"))
    sInv.conds.add(XCond("G2:G${last + 500}", "lt", "0", "", 0))
    sInv.conds.add(XCond("G2:G${last + 500}", "between", "0", "${d.warn}", 1))

    // ----- ۱. داشبورد -----
    val sD = XSheet(SH_DASH)
    sD.widths = listOf(34.0, 16.0, 16.0, 3.0, 12.0, 12.0, 12.0, 12.0, 12.0, 12.0, 12.0, 12.0)
    val rTitle = sD.add(XS("گزارش موجودی انبار Rz", Sty.TITLE))
    sD.heights[rTitle] = 28.0
    sD.add(XS("تاریخ گزارش: " + Jalali.format(d.today) + "   ·   تهیه‌شده توسط: " + d.user, Sty.SUB))
    sD.add(XS("آستانه‌ی «نزدیک به انقضا»: " + toFa("${d.warn}") + " روز (طبق تنظیمات اعلان برنامه)", Sty.SUB))
    sD.blank()
    sD.add(*header("شاخص", "مقدار", "درصد"))
    val rTotal = sD.rows.size + 1
    sD.add(XS("کل کالاها (ردیف‌های ثبت‌شده)", Sty.KLABEL), XF("COUNTA(${inv}!A:A)-1", d.total, Sty.KVAL), null)
    sD.add(XS("مجموع تعداد (عدد)", Sty.KLABEL), XF("SUM(${inv}!E:E)", d.units, Sty.KVAL), null)
    val rOk = sD.rows.size + 1
    sD.add(XS("کالاهای سالم", Sty.KLABEL), XF("COUNTIF(${inv}!H:H,\"${statusName(ST_OK)}\")", d.ok, Sty.KVAL), XF("IF(B$rTotal=0,0,B$rOk/B$rTotal)", d.pct(d.ok), Sty.PCT))
    val rNear = sD.rows.size + 1
    sD.add(XS("نزدیک به انقضا", Sty.KLABEL), XF("COUNTIF(${inv}!H:H,\"${statusName(ST_NEAR)}\")", d.near, Sty.KVAL), XF("IF(B$rTotal=0,0,B$rNear/B$rTotal)", d.pct(d.near), Sty.PCT))
    val rExp = sD.rows.size + 1
    sD.add(XS("منقضی‌شده", Sty.KLABEL), XF("COUNTIF(${inv}!H:H,\"${statusName(ST_EXPIRED)}\")", d.expired, Sty.KVAL), XF("IF(B$rTotal=0,0,B$rExp/B$rTotal)", d.pct(d.expired), Sty.PCT))
    sD.blank()
    sD.add(*header("آمار خلاصه", "مقدار"))
    val rAvg = sD.rows.size + 1
    sD.add(XS("میانگین تعداد برای هر کالا", Sty.KLABEL), XF("IF(B$rTotal=0,0,B${rTotal + 1}/B$rTotal)", d.avgQty, Sty.DEC))
    sD.add(XS("کمترین روز مانده (منفی یعنی منقضی)", Sty.KLABEL), XF("IF(B$rTotal=0,\"—\",MIN(${inv}!G:G))", d.minDays ?: "—", Sty.CENTER))
    sD.add(XS("بیشترین روز مانده", Sty.KLABEL), XF("IF(B$rTotal=0,\"—\",MAX(${inv}!G:G))", d.maxDays ?: "—", Sty.CENTER))
    val usedMains = d.mains.count { it.products > 0 }
    val rUsed = sD.rows.size + 1
    // بعد از این ردیف: یک ردیف خالی، یک ردیف عنوان، و سپس سه دسته‌ی اصلی
    val mFirst = rUsed + 3
    sD.add(XS("تعداد دسته‌های اصلی دارای کالا", Sty.KLABEL), XF("SUMPRODUCT(--(B$mFirst:B${mFirst + 2}>0))", usedMains, Sty.CENTER))
    sD.blank()
    sD.add(*header("توزیع دسته‌ها", "تعداد کالا", "مجموع تعداد"))
    val firstMain = sD.rows.size + 1
    check(firstMain == mFirst)
    for (m in d.mains) {
        val rr = sD.rows.size + 1
        sD.add(
            XS(m.name, Sty.KLABEL),
            XF("COUNTIF(${inv}!C:C,A$rr)", m.products, Sty.INT),
            XF("SUMIF(${inv}!C:C,A$rr,${inv}!E:E)", m.units, Sty.INT)
        )
    }
    sD.merges.add("A1:C1")
    sD.charts.add(
        XChart(
            "pie", "وضعیت انقضا", "تعداد کالا", "${q(SH_DASH)}!A${rOk}:A${rExp}", "${q(SH_DASH)}!B${rOk}:B${rExp}",
            listOf("کالاهای سالم", "نزدیک به انقضا", "منقضی‌شده"), listOf(d.ok.toDouble(), d.near.toDouble(), d.expired.toDouble()),
            listOf("21865B", "D99527", "D94B50"), 4, 4, 12, 19
        )
    )
    sD.charts.add(
        XChart(
            "bar", "توزیع کالاها بر اساس دسته", "تعداد کالا", "${q(SH_DASH)}!A${firstMain}:A${firstMain + 2}", "${q(SH_DASH)}!B${firstMain}:B${firstMain + 2}",
            d.mains.map { it.name }, d.mains.map { it.products.toDouble() }, listOf("1769AA"), 4, 20, 12, 36
        )
    )
    check(rAvg > 0 && rUsed > 0)

    // ----- ۳. گزارش انقضا -----
    val sE = XSheet(SH_EXP)
    sE.widths = listOf(34.0, 18.0, 14.0, 16.0)
    sE.freezeRows = 1
    sE.add(*header("نام کالا", "تاریخ انقضا (شمسی)", "روز مانده", "وضعیت انقضا"))
    for (r in d.rows) sE.add(XS(r.name, Sty.NAME), XS(r.date, Sty.CENTER), XN(r.days.toDouble(), Sty.INT), XS(statusName(r.status), Sty.CENTER))
    sE.filter = "A1:D${n + 1}"
    sE.conds.addAll(statusCond("D2:D${last + 500}"))
    sE.conds.add(XCond("C2:C${last + 500}", "lt", "0", "", 0))
    sE.conds.add(XCond("C2:C${last + 500}", "between", "0", "${d.warn}", 1))

    // ----- ۴ و ۵. منقضی‌ها و نزدیک به انقضا -----
    fun listSheet(name: String, rows: List<InvRow>, daysTitle: String, dayOf: (InvRow) -> Int, empty: String, dxf: Int): XSheet {
        val s = XSheet(name)
        s.widths = listOf(34.0, 18.0, 20.0, 10.0, 16.0, 14.0)
        s.freezeRows = 1
        s.add(*header("نام کالا", "بارکد", "دسته", "تعداد", "تاریخ انقضا (شمسی)", daysTitle))
        if (rows.isEmpty()) {
            s.add(XS(empty, Sty.NOTE))
        } else {
            for (r in rows) s.add(XS(r.name, Sty.NAME), XS(r.barcode, Sty.CENTER), XS(r.catPath.replace(CAT_SEP, " › "), Sty.CENTER), XN(r.qty.toDouble(), Sty.INT), XS(r.date, Sty.CENTER), XN(dayOf(r).toDouble(), Sty.INT))
            s.filter = "A1:F${rows.size + 1}"
            s.conds.add(XCond("F2:F${rows.size + 1}", "lt", "1000000", "", dxf))
        }
        return s
    }
    val sX = listSheet(SH_EXPIRED, d.rows.filter { it.status == ST_EXPIRED }.sortedBy { it.days }, "روز از انقضا گذشته", { -it.days }, "کالای منقضی‌شده‌ای وجود ندارد.", 0)
    val sN = listSheet(SH_NEAR, d.rows.filter { it.status == ST_NEAR }.sortedBy { it.days }, "روز مانده", { it.days }, "کالایی در بازه‌ی نزدیک به انقضا نیست.", 1)

    // ----- ۶. دسته‌ها -----
    val sC = XSheet(SH_CATS)
    sC.widths = listOf(16.0, 22.0, 14.0, 14.0, 12.0, 14.0, 12.0)
    sC.freezeRows = 1
    sC.add(*header("دسته‌ی اصلی", "زیردسته", "تعداد کالا", "مجموع تعداد", "منقضی", "نزدیک به انقضا", "سالم"))
    for (s in d.subs) {
        val rr = sC.rows.size + 1
        val base = "${inv}!C:C,A$rr,${inv}!D:D,B$rr"
        sC.add(
            XS(s.main, Sty.CENTER), XS(s.sub, Sty.CENTER),
            XF("COUNTIFS($base)", s.products, Sty.INT),
            XF("SUMIFS(${inv}!E:E,$base)", s.units, Sty.INT),
            XF("COUNTIFS($base,${inv}!H:H,\"${statusName(ST_EXPIRED)}\")", s.expired, Sty.INT),
            XF("COUNTIFS($base,${inv}!H:H,\"${statusName(ST_NEAR)}\")", s.near, Sty.INT),
            XF("COUNTIFS($base,${inv}!H:H,\"${statusName(ST_OK)}\")", s.ok, Sty.INT)
        )
    }
    if (d.subs.isEmpty()) {
        sC.add(XS("هنوز کالایی ثبت نشده است.", Sty.NOTE))
    } else {
        val e = d.subs.size + 1
        sC.add(
            XS("جمع کل", Sty.KLABEL), XS("", Sty.KLABEL),
            XF("SUM(C2:C$e)", d.total, Sty.KVAL), XF("SUM(D2:D$e)", d.units, Sty.KVAL),
            XF("SUM(E2:E$e)", d.expired, Sty.KVAL), XF("SUM(F2:F$e)", d.near, Sty.KVAL), XF("SUM(G2:G$e)", d.ok, Sty.KVAL)
        )
        sC.filter = "A1:G$e"
    }

    // ----- ۷. سابقه فعالیت -----
    val sH = XSheet(SH_HIST)
    sH.widths = listOf(14.0, 10.0, 16.0, 16.0, 30.0, 40.0)
    sH.freezeRows = 1
    sH.add(*header("تاریخ (شمسی)", "ساعت", "کاربر", "عملیات", "کالا", "جزئیات"))
    if (d.hist.isEmpty()) {
        sH.add(XS("هنوز فعالیتی ثبت نشده است. سابقه از زمان به‌روزرسانی برنامه به بعد، روی همین گوشی ثبت می‌شود.", Sty.NOTE))
    } else {
        for (h in d.hist) sH.add(XS(h.date, Sty.CENTER), XS(h.time, Sty.CENTER), XS(h.user, Sty.CENTER), XS(h.action, Sty.CENTER), XS(h.product, Sty.NAME), XS(h.detail, Sty.NAME))
        sH.filter = "A1:F${d.hist.size + 1}"
    }

    return writeXlsx(listOf(sD, sInv, sE, sX, sN, sC, sH))
}
