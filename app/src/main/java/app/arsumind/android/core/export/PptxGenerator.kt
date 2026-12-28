package app.arsumind.android.core.export

import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class PptSlide(
    val title: String,
    val bullets: List<String>
)

/**
 * Pure Kotlin OpenXML (.pptx) slide deck generator.
 * Builds a valid multi-slide PowerPoint presentation with ARSU Mind / brand accent styling.
 */
object PptxGenerator {

    fun buildSlidesFromMarkdown(title: String, markdown: String): List<PptSlide> {
        val slides = mutableListOf<PptSlide>()
        var currentTitle = title.ifBlank { "Presentation" }
        val currentBullets = mutableListOf<String>()

        markdown.lines().forEach { raw ->
            val t = raw.trim()
            if (t.isEmpty()) return@forEach
            if (t.startsWith("#")) {
                if (currentBullets.isNotEmpty()) {
                    slides.add(PptSlide(currentTitle, currentBullets.toList()))
                    currentBullets.clear()
                }
                currentTitle = t.trimStart('#', ' ')
            } else {
                val clean = t.removePrefix("- ").removePrefix("* ").replace("**", "")
                currentBullets.add(clean)
                if (currentBullets.size >= 6) {
                    slides.add(PptSlide(currentTitle, currentBullets.toList()))
                    currentBullets.clear()
                }
            }
        }
        if (currentBullets.isNotEmpty() || slides.isEmpty()) {
            slides.add(PptSlide(currentTitle, currentBullets.toList()))
        }
        return slides.flatMap { slide ->
            val pages = mutableListOf<PptSlide>()
            val points = mutableListOf<String>()
            var used = 0
            fun flush() {
                if (points.isNotEmpty()) pages.add(PptSlide(slide.title, points.toList()))
                points.clear()
                used = 0
            }
            for (point in slide.bullets) {
                var remaining = point
                while (remaining.isNotEmpty()) {
                    val cut = if (remaining.length <= 260) remaining.length else {
                        val space = remaining.lastIndexOf(' ', 260)
                        if (space > 100) space else if (remaining[259].isHighSurrogate()) 259 else 260
                    }
                    val part = remaining.take(cut)
                    val cost = (part.length + 53) / 54
                    if (used + cost > 9) flush()
                    points.add(part)
                    used += cost
                    remaining = remaining.drop(cut).trimStart()
                }
            }
            flush()
            pages.ifEmpty { listOf(slide) }
        }
    }

    fun writePresentation(slides: List<PptSlide>, targetFile: File, accentHex: String = "A99BFF"): File {
        require(slides.isNotEmpty()) { "Presentation needs at least one slide." }
        targetFile.parentFile?.mkdirs()
        val cleanAccent = accentHex.removePrefix("#").takeIf { it.matches(Regex("[0-9a-fA-F]{6}")) } ?: "A99BFF"

        FileOutputStream(targetFile).use { fos ->
            ZipOutputStream(fos).use { zip ->
                writeEntry(zip, "[Content_Types].xml", contentTypesXml(slides.size))
                writeEntry(zip, "_rels/.rels", rootRelsXml())
                writeEntry(zip, "ppt/presentation.xml", presentationXml(slides.size))
                writeEntry(zip, "ppt/_rels/presentation.xml.rels", presentationRelsXml(slides.size))
                writeEntry(zip, "ppt/theme/theme1.xml", themeXml(cleanAccent))
                writeEntry(zip, "ppt/slideMasters/slideMaster1.xml", slideMasterXml())
                writeEntry(zip, "ppt/slideMasters/_rels/slideMaster1.xml.rels", slideMasterRelsXml())
                writeEntry(zip, "ppt/slideLayouts/slideLayout1.xml", slideLayoutXml())
                writeEntry(zip, "ppt/slideLayouts/_rels/slideLayout1.xml.rels", slideLayoutRelsXml())
                slides.forEachIndexed { idx, slide ->
                    writeEntry(zip, "ppt/slides/slide${idx + 1}.xml", slideXml(slide, idx == 0, cleanAccent))
                    writeEntry(zip, "ppt/slides/_rels/slide${idx + 1}.xml.rels", slideRelsXml())
                }
            }
        }
        return targetFile
    }

    private fun writeEntry(zip: ZipOutputStream, name: String, content: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun xmlEsc(s: String): String = buildString(s.length) {
        for (ch in s) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> if (ch.code >= 0x20 || ch == '\n' || ch == '\r' || ch == '\t') append(ch)
            }
        }
    }

    private fun contentTypesXml(slideCount: Int): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
        append("""<Default Extension="xml" ContentType="application/xml"/>""")
        append("""<Override PartName="/ppt/presentation.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml"/>""")
        append("""<Override PartName="/ppt/slideMasters/slideMaster1.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slideMaster+xml"/>""")
        append("""<Override PartName="/ppt/slideLayouts/slideLayout1.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slideLayout+xml"/>""")
        append("""<Override PartName="/ppt/theme/theme1.xml" ContentType="application/vnd.openxmlformats-officedocument.theme+xml"/>""")
        for (i in 1..slideCount) {
            append("""<Override PartName="/ppt/slides/slide$i.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slide+xml"/>""")
        }
        append("""</Types>""")
    }

    private fun rootRelsXml(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="ppt/presentation.xml"/>""" +
            """</Relationships>"""

    private fun slideRelsXml(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout" Target="../slideLayouts/slideLayout1.xml"/>""" +
            """</Relationships>"""

    private fun slideMasterRelsXml(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout" Target="../slideLayouts/slideLayout1.xml"/>""" +
            """<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/theme" Target="../theme/theme1.xml"/>""" +
            """</Relationships>"""

    private fun slideLayoutRelsXml(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster" Target="../slideMasters/slideMaster1.xml"/>""" +
            """</Relationships>"""

    private fun slideMasterXml(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<p:sldMaster xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">""" +
            """<p:cSld><p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/></p:spTree></p:cSld>""" +
            """<p:clrMap bg1="dk1" tx1="lt1" bg2="dk2" tx2="lt2" accent1="accent1" accent2="accent2" accent3="accent3" accent4="accent4" accent5="accent5" accent6="accent6" hlink="hlink" folHlink="folHlink"/>""" +
            """<p:sldLayoutIdLst><p:sldLayoutId id="2147483649" r:id="rId1"/></p:sldLayoutIdLst>""" +
            """</p:sldMaster>"""

    private fun slideLayoutXml(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<p:sldLayout xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" type="blank" preserve="1">""" +
            """<p:cSld name="Blank"><p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/></p:spTree></p:cSld>""" +
            """<p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr>""" +
            """</p:sldLayout>"""

    private fun themeXml(accentHex: String): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<a:theme xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" name="ARSU Mind">""" +
            """<a:themeElements>""" +
            """<a:clrScheme name="ARSU">""" +
            """<a:dk1><a:srgbClr val="0B0D18"/></a:dk1><a:lt1><a:srgbClr val="F5F5FF"/></a:lt1>""" +
            """<a:dk2><a:srgbClr val="15182B"/></a:dk2><a:lt2><a:srgbClr val="E2E8F0"/></a:lt2>""" +
            """<a:accent1><a:srgbClr val="$accentHex"/></a:accent1><a:accent2><a:srgbClr val="22D3EE"/></a:accent2>""" +
            """<a:accent3><a:srgbClr val="A78BFA"/></a:accent3><a:accent4><a:srgbClr val="34D399"/></a:accent4>""" +
            """<a:accent5><a:srgbClr val="FBBF24"/></a:accent5><a:accent6><a:srgbClr val="F87171"/></a:accent6>""" +
            """<a:hlink><a:srgbClr val="22D3EE"/></a:hlink><a:folHlink><a:srgbClr val="A99BFF"/></a:folHlink>""" +
            """</a:clrScheme>""" +
            """<a:fontScheme name="ARSU"><a:majorFont><a:latin typeface="Calibri"/></a:majorFont><a:minorFont><a:latin typeface="Calibri"/></a:minorFont></a:fontScheme>""" +
            """<a:fmtScheme name="ARSU"><a:fillStyleLst><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:fillStyleLst><a:lnStyleLst><a:ln w="9525"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln><a:ln w="9525"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln><a:ln w="9525"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln></a:lnStyleLst><a:effectStyleLst><a:effectStyle><a:effectLst/></a:effectStyle><a:effectStyle><a:effectLst/></a:effectStyle><a:effectStyle><a:effectLst/></a:effectStyle></a:effectStyleLst><a:bgFillStyleLst><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:bgFillStyleLst></a:fmtScheme>""" +
            """</a:themeElements></a:theme>"""

    private fun presentationXml(slideCount: Int): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<p:presentation xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">""")
        append("""<p:sldMasterIdLst><p:sldMasterId id="2147483648" r:id="rIdMaster1"/></p:sldMasterIdLst>""")
        append("""<p:sldIdLst>""")
        for (i in 1..slideCount) {
            append("""<p:sldId id="${255 + i}" r:id="rId$i"/>""")
        }
        append("""</p:sldIdLst><p:sldSz cx="12192000" cy="6858000" type="screen16x9"/><p:notesSz cx="6858000" cy="9144000"/></p:presentation>""")
    }

    private fun presentationRelsXml(slideCount: Int): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        append("""<Relationship Id="rIdMaster1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster" Target="slideMasters/slideMaster1.xml"/>""")
        append("""<Relationship Id="rIdTheme1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/theme" Target="theme/theme1.xml"/>""")
        for (i in 1..slideCount) {
            append("""<Relationship Id="rId$i" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide" Target="slides/slide$i.xml"/>""")
        }
        append("""</Relationships>""")
    }

    private fun slideXml(slide: PptSlide, isCover: Boolean, accentHex: String): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<p:sld xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">""")
        append("""<p:cSld><p:bg><p:bgPr><a:solidFill><a:srgbClr val="0B0D18"/></a:solidFill></p:bgPr></p:bg>""")
        append("""<p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/>""")
        // Accent bar
        append("""<p:sp><p:nvSpPr><p:cNvPr id="2" name="Bar"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr><p:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="180000" cy="6858000"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom><a:solidFill><a:srgbClr val="$accentHex"/></a:solidFill></p:spPr></p:sp>""")
        // Title box
        val titleSize = when {
            slide.title.length > 70 -> 2000
            slide.title.length > 35 -> 2600
            isCover -> 4000
            else -> 3000
        }
        append("""<p:sp><p:nvSpPr><p:cNvPr id="3" name="Title"/><p:cNvSpPr txBox="1"/><p:nvPr/></p:nvSpPr>""")
        append("""<p:spPr><a:xfrm><a:off x="700000" y="650000"/><a:ext cx="10500000" cy="1100000"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></p:spPr>""")
        append("""<p:txBody><a:bodyPr><a:normAutofit/></a:bodyPr><a:lstStyle/><a:p><a:r><a:rPr sz="$titleSize" b="1"><a:solidFill><a:srgbClr val="F5F5FF"/></a:solidFill></a:rPr><a:t>${xmlEsc(slide.title)}</a:t></a:r></a:p></p:txBody></p:sp>""")
        // Bullets box
        append("""<p:sp><p:nvSpPr><p:cNvPr id="4" name="Body"/><p:cNvSpPr txBox="1"/><p:nvPr/></p:nvSpPr>""")
        append("""<p:spPr><a:xfrm><a:off x="700000" y="2000000"/><a:ext cx="10500000" cy="4000000"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></p:spPr>""")
        append("""<p:txBody><a:bodyPr wrap="square"><a:normAutofit/></a:bodyPr><a:lstStyle/>""")
        if (slide.bullets.isEmpty()) {
            append("""<a:p><a:r><a:rPr sz="1800"><a:solidFill><a:srgbClr val="A8A8C2"/></a:solidFill></a:rPr><a:t></a:t></a:r></a:p>""")
        } else {
            slide.bullets.forEach { b ->
                append("""<a:p><a:r><a:rPr sz="2000"><a:solidFill><a:srgbClr val="E2E8F0"/></a:solidFill></a:rPr><a:t>• ${xmlEsc(b)}</a:t></a:r></a:p>""")
            }
        }
        append("""</p:txBody></p:sp></p:spTree></p:cSld></p:sld>""")
    }
}
