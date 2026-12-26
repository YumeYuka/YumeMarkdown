/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.core

import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SvgDocumentParserTest {
    @Test
    fun relativeRootDimensionsAgreeBetweenInlineAndStandaloneSvg() {
        for ((font, width) in listOf("125%" to 40f, "1.5em" to 48f, "12pt" to 32f)) {
            val markup = """<svg width="2em" height="1rem" style="font-size:$font" viewBox="0 0 2 1"><rect width="2" height="1"/></svg>"""
            val expected = width to width / 2
            val svg = assertNotNull(sanitizeSvgDocument(markup))
            assertEquals(expected, resolveSvgIntrinsicDimensions(svg))
            assertTrue("height=\"1rem\"" in svg.markup)
            assertTrue("height=\"${expected.second}\"" in svg.rasterMarkup)
            assertTrue("width=\"$width\"" in svg.rasterMarkup)
            val inline = GithubHtmlParser.parse(markup).children.first() as HtmlElement
            assertEquals(expected, resolveSvgIntrinsicDimensions(inline))
        }
        val shorthand = assertNotNull(sanitizeSvgDocument("""<svg width="2em" height="1em" style="font:italic 600 18px/1.5 sans-serif"/>"""))
        assertEquals(36f to 18f, resolveSvgIntrinsicDimensions(shorthand))
    }

    @Test
    fun fontCascadeAndCaseSensitiveVariablesReachTheNativePoster() {
        val doc = assertNotNull(sanitizeSvgDocument("""
            <svg viewBox="0 0 200 32" style="--Size:18px;--size:12px">
              <style>:root { --Ink: #123456; --Label:var(--Ink) }
                .label { font-size:7px;font:italic 600 16px/1.2 sans-serif;font-size:var(--Size);fill:var(--Label) }
              </style>
              <text class="label" y="16">Hello</text>
              <text style="font-size:var(--size);fill:var(--missing, #456789)">World</text>
            </svg>
        """.trimIndent()))
        val poster = doc.rasterMarkup
        for (part in listOf("font-size: 18px", "font-size: 12px", "font-style: italic", "font-weight: 600", "fill: #123456", "fill: #456789")) {
            assertTrue(part in poster, poster)
        }
        assertFalse("var(" in poster, poster)
        assertEquals(doc, sanitizeSvgDocument(doc.markup))
    }

    @Test
    fun svgPresentationVariablesRespectGroupsAndFallbacks() {
        val doc = assertNotNull(sanitizeSvgDocument("""
            <svg viewBox="0 0 200 40" style="--Ink:#123456;--Font:14px">
              <g style="--Ink:#654321"><text fill="var(--Ink)" font-size="var(--Font)">A</text></g>
              <text fill="var(--Ink)" style="font:bold var(--Font) serif;font-size:17px">B</text>
              <text fill="var(--missing, rgb(5, 6, 7))">C</text>
            </svg>
        """.trimIndent()))
        val poster = doc.rasterMarkup
        for (part in listOf("fill=\"#654321\"", "fill=\"#123456\"", "font-size=\"14px\"",
            "font-size: 17px", "font-weight: bold", "fill=\"rgb(5, 6, 7)\"")) {
            assertTrue(part in poster, poster)
        }
        assertFalse("var(" in poster, poster)
        val fallback = assertNotNull(sanitizeSvgDocument("""<svg><text font-size="var(--a, 19px)">X</text></svg>"""))
        assertTrue("font-size=\"19px\"" in fallback.rasterMarkup)
    }

    @Test
    fun foreignObjectPosterKeepsInlineLabelFontAndAlignment() {
        val markup = """<svg viewBox="0 0 120 40"><foreignObject x="5" width="100" height="32"><div style="font:700 17px serif;color:#123456;text-align:right">Stars</div></foreignObject></svg>"""
        val poster = assertNotNull(sanitizeSvgDocument(markup)).rasterMarkup
        for (part in listOf("font-size=\"17px\"", "font-family=\"serif\"", "font-weight=\"700\"", "x=\"105.0\"", "text-anchor=\"end\"", "fill=\"#123456\"")) {
            assertTrue(part in poster, poster)
        }
    }

    @Test
    fun embeddedBadgeSvgIsSanitizedBeforeEncodingAndCannotLoadAnotherSvg() {
        val other = Base64.encode("<svg><circle r='4'/></svg>".encodeToByteArray())
        val icon = """<svg viewBox='0 0 24 24' onload='bad()'><script>bad()</script><path d='M0 0H24V24Z'/><image href='https://bad.test'/><image href='data:image/svg+xml;base64,$other'/></svg>"""
        val xml = icon.replace("<", "&lt;").replace(">", "&gt;")
        val escaped = icon.replace("<", "%3C").replace(">", "%3E")
        for (uri in listOf(";utf8,$xml", ";charset=utf-8,$escaped", ";base64,${Base64.encode(icon.encodeToByteArray())}")) {
            val source = """<svg><image href="data:image/svg+xml$uri"/></svg>"""
            val doc = assertNotNull(sanitizeSvgDocument(source))
            val payload = doc.markup.substringAfter("data:image/svg+xml;base64,", "").substringBefore('"')
            val clean = Base64.decode(payload).decodeToString()
            assertTrue("M0 0H24V24Z" in clean, clean)
            assertFalse("bad" in clean || "script" in clean || "href" in clean, clean)
            assertEquals(doc.markup, assertNotNull(sanitizeSvgDocument(doc.markup)).markup)
        }
    }

    @Test
    fun malformedBadgeImagesDoNotDiscardTheOuterBadge() {
        for (uri in listOf(";utf8,not-an-svg", ";base64,AAAA", ";base64,!", ";charset=unknown,%3Csvg/%3E")) {
            val doc = assertNotNull(sanitizeSvgDocument("""<svg><image href="data:image/svg+xml$uri"/><text>Go</text></svg>"""))
            assertFalse("href" in doc.markup, doc.markup)
            assertTrue(">Go<" in doc.markup)
        }
    }

    @Test
    fun linkedSponsorImagesKeepTheirGraphicsButNotTheLink() {
        val images =
            (1..38).joinToString("") {
                """<a href="https://example.org/$it" transform="translate($it 0)"><image width="5" height="5" xlink:href="data:image/png;base64,AAAA"/></a>"""
            }
        val doc =
            assertNotNull(sanitizeSvgDocument("""<svg width="800" height="1020">$images</svg>"""))
        assertEquals(38, Regex("<image ").findAll(doc.markup).count())
        assertEquals(38, Regex("data:image/png").findAll(doc.markup).count())
        assertTrue(doc.markup.contains("translate(38 0)"))
        assertFalse(doc.markup.contains("example.org"))
        assertFalse(doc.usesStaticSnapshot)
    }

    @Test
    fun wrappedSvgGeometrySurvivesBothPipelinesWithoutAllowingUrlsOrOversizedPaths() {
        val source = "<svg viewBox=\"0 0 40 20\">" +
            "<path d=\"M1 2\nL3\t4Z\"/><polyline points=\"1,2\n3,4\"/>" +
            "<path d=\"M0 0\nurl(https://example.org/bad)\"/>" +
            "<path d=\"M0 0${"L1 1".repeat(1024)}\"/></svg>"
        val markup = assertNotNull(sanitizeSvgDocument(source)).markup
        assertTrue("M1 2 L3 4Z" in markup && "1,2 3,4" in markup, markup)
        assertFalse("example.org" in markup || "L1 1" in markup)
        val svg = GithubHtmlParser.parse(source).children.single() as HtmlElement
        val shapes = svg.children.filterIsInstance<HtmlElement>()
        assertEquals("M1 2 L3 4Z", shapes[0].attr("d"))
        assertEquals("1,2 3,4", shapes[1].attr("points"))
        assertNull(shapes[2].attr("d"))
        assertNull(shapes[3].attr("d"))
    }

    @Test
    fun inlineSvgAnchorsPreserveGeometryAndOuterHtmlLinks() {
        val doc =
            GithubHtmlParser.parse(
                """<p><a href="https://example.org/"><svg viewBox="0 0 20 20"><a href="#item"><rect width="12" height="12"/></a></svg></a></p>""",
            )
        val outer = (doc.children.single() as HtmlElement).children.single() as HtmlElement
        assertEquals("a", outer.tag)
        val group = (outer.children.single() as HtmlElement).children.single() as HtmlElement
        assertEquals("g", group.tag)
        assertNull(group.attr("href"))
        assertEquals("rect", (group.children.single() as HtmlElement).tag)
    }

    @Test
    fun preservesTextPlacementAndLocalDefinitions() {
        val document =
            assertNotNull(
                sanitizeSvgDocument(
                    """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 200 40"><defs><path id="baseline" d="M0 20H200"/></defs><text textLength="180" lengthAdjust="spacingAndGlyphs" letter-spacing="1"><tspan dx="2" dy="3" rotate="5">Text</tspan><textPath href="#baseline" startOffset="10">Path</textPath></text><use href="#baseline"/></svg>""",
                ),
            )
        for (attribute in
            listOf(
                "textLength=\"180\"",
                "lengthAdjust=\"spacingAndGlyphs\"",
                "letter-spacing=\"1\"",
                "dx=\"2\"",
                "dy=\"3\"",
                "rotate=\"5\"",
                "href=\"#baseline\"",
                "startOffset=\"10\"",
            )) {
            assertTrue(document.markup.contains(attribute), "Lost $attribute: ${document.markup}")
        }
    }

    @Test
    fun preservesStylesAfterCommentsAndFontSourceFormat() {
        val document =
            assertNotNull(
                sanitizeSvgDocument(
                    """<svg viewBox="0 0 200 40"><style>/* generated */ .label { font: bold 12px sans-serif; letter-spacing: 1px; } @font-face { font-family: Embedded; src: url(data:font/woff2;base64,d09GMg==) format('woff2'); }</style><text class="label">Text</text></svg>""",
                ),
            )
        assertTrue(document.markup.contains("12px"), document.markup)
        assertTrue(document.markup.contains("letter-spacing"), document.markup)
        assertTrue(document.markup.contains("data:font/woff2"), document.markup)
        assertTrue(document.rasterMarkup.contains("data:font/woff2"), document.rasterMarkup)
        assertFalse(document.rasterMarkup.contains("https://bad"))
        assertTrue(document.usesStaticSnapshot)
    }

    @Test
    fun preservesAnimationTargetAttributes() {
        val document =
            assertNotNull(
                sanitizeSvgDocument(
                    """<svg viewBox="0 0 20 20"><rect width="20" height="20"><animate attributeName="opacity" values="0;1;0" dur="2s" repeatCount="indefinite"/></rect></svg>""",
                ),
            )
        assertTrue(document.markup.contains("attributeName=\"opacity\""), document.markup)
        assertTrue(document.markup.contains("repeatCount=\"indefinite\""), document.markup)
    }

    @Test
    fun staticSvgKeepsViewBoxAndSafePresentation() {
        val document =
            assertNotNull(
                sanitizeSvgDocument(
                    "<svg viewBox=\"0 0 40 20\"><rect class=\"shape\" width=\"40\" height=\"20\"/><style>.shape { fill: red }</style></svg>",
                ),
            )
        assertEquals(SvgViewBox(0f, 0f, 40f, 20f), document.viewBox)
        assertFalse(document.usesStaticSnapshot)
        assertTrue(document.markup.contains("fill: red"))
    }

    @Test
    fun smilSetAndAnimateKeepAPlayableTimelineAsWellAsAStaticPoster() {
        for (animation in
            listOf(
                "<set attributeName=\"opacity\" to=\"0\"/>",
                "<animate attributeName=\"x\" from=\"0\" to=\"10\" dur=\"1s\"/>",
            )) {
            val document =
                assertNotNull(
                    sanitizeSvgDocument(
                        "<svg viewBox=\"0 0 10 10\"><rect width=\"10\" height=\"10\">$animation</rect></svg>",
                    ),
                )
            assertTrue(document.usesStaticSnapshot)
            assertNotNull(document.timeline)
            assertFalse("<set" in document.rasterMarkup || "<animate" in document.rasterMarkup)
        }
    }

    @Test
    fun keyframesAndEmbeddedFontUseStaticSnapshotButRemoteFontDoesNotSurvive() {
        val source =
            """<svg viewBox="0 0 10 10"><style>@keyframes pulse { from { opacity: 0 } to { opacity: 1 } } .x { animation: pulse 1s; background-image: url(https://bad); } @font-face { font-family: Embedded; src: url(data:font/woff2;base64,d09GMg==) } @font-face { font-family: Remote; src: url(https://bad/font.woff2) }</style><text class="x" onclick="bad()">Hi</text><script>bad()</script></svg>"""
        val document = assertNotNull(sanitizeSvgDocument(source))
        assertTrue(document.usesStaticSnapshot)
        assertTrue(document.markup.contains("@keyframes pulse"))
        assertTrue(document.markup.contains("data:font/woff2"), document.markup)
        assertFalse(document.markup.contains("https://bad"))
        assertFalse(document.markup.contains("onclick"))
        assertFalse(document.markup.contains("<script"))
    }

    @Test
    fun malformedAndNonSvgInputAreRejected() {
        assertNull(sanitizeSvgDocument("<html><body>not svg</body></html>"))
        assertNull(sanitizeSvgDocument("<svg><rect></svg>"))
    }

    @Test
    fun preservesGradientClipMaskAndCanonicalMarkupAcrossSanitization() {
        val source =
            """<svg xmlns:xlink="http://www.w3.org/1999/xlink" viewBox="0 0 40 20"><defs><linearGradient id="paint" gradientUnits="userSpaceOnUse" gradientTransform="translate(2)" spreadMethod="reflect"><stop offset="0" stop-color="red"/></linearGradient><clipPath id="clip" clipPathUnits="userSpaceOnUse"><rect width="10" height="10"/></clipPath><mask id="mask" maskUnits="userSpaceOnUse" maskContentUnits="userSpaceOnUse"><use xlink:href="#clip"/></mask></defs><path fill="url(#paint)" clip-path="url('#clip')" mask="url(#mask)" d="M0 0H20"/></svg>"""
        val document = assertNotNull(sanitizeSvgDocument(source))
        for (attribute in
            listOf(
                "gradientUnits=",
                "gradientTransform=",
                "spreadMethod=",
                "clipPathUnits=",
                "maskUnits=",
                "maskContentUnits=",
                "xlink:href=",
                "clip-path=",
                "mask=",
            )) {
            assertTrue(attribute in document.markup, "Lost $attribute: ${document.markup}")
        }
        assertEquals(document, sanitizeSvgDocument(document.markup))
    }

    @Test
    fun rejectsAnimationCodeAndNonlocalReferencesWithoutLosingSafeGeometry() {
        val source =
            """<svg viewBox="0 0 20 20"><path id="p" fill="url(https://bad/paint)" stroke="u\72l(#p)"/><use href="file:///bad"/><textPath href="#p" startOffset="2">Text</textPath><rect><animate attributeName="href" to="https://bad"/><set attributeName="onload" to="alert(1)"/><animate attributeName="style" values="fill:red"/><animate attributeName="viewBox" values="0 0 20 20;0 0 10 10" dur="1s" repeatCount="indefinite"/></rect></svg>"""
        val document = assertNotNull(sanitizeSvgDocument(source))
        for (unsafe in
            listOf(
                "https://",
                "file:",
                "u\\72l",
                "attributeName=\"href\"",
                "attributeName=\"onload\"",
                "attributeName=\"style\"",
            )) {
            assertFalse(unsafe in document.markup, document.markup)
        }
        assertTrue("attributeName=\"viewBox\"" in document.markup, document.markup)
        assertTrue("href=\"#p\"" in document.markup, document.markup)
    }

    @Test
    fun ordinaryCssCannotLoadUrlsOrInjectElements() {
        val source =
            """<svg><style>.safe { font: bold 12px sans-serif; letter-spacing: 1px; fill: url(#paint); stroke: url(file:///bad); } .bad { font-family: '&lt;/style&gt;&lt;script&gt;bad()&lt;/script&gt;'; }</style><text style="font-size: 15px; fill: u\72l(https://bad); stroke: expression(alert(1));" onclick="bad()">Safe</text></svg>"""
        val document = assertNotNull(sanitizeSvgDocument(source))
        for (unsafe in
            listOf("url(", "u\\72l", "expression(", "onclick", "<script", "</style><script")) {
            assertFalse(unsafe in document.markup, document.markup)
        }
        assertTrue("font-size: 15px" in document.markup, document.markup)
    }

    @Test
    fun inlineSvgUsesTheSameAttributeAndStylePolicy() {
        val source =
            """<svg viewBox="0 0 20 20"><style onload="bad()" href="https://bad" style="font-size: 10px">/* generated */ .label { font: bold 12px sans-serif; letter-spacing: 1px; fill: url(#p); }</style><defs><path id="p"/></defs><text class="label" textLength="10" dx="2"><textPath href="#p" startOffset="3">Text</textPath></text><use href="https://bad"/><set attributeName="opacity" to="0" repeatCount="indefinite"/></svg>"""
        val root = GithubHtmlParser.parse(source).children.single() as HtmlElement
        val nodes =
            sequence<HtmlElement> {
                    suspend fun SequenceScope<HtmlElement>.visit(element: HtmlElement) {
                        yield(element)
                        for (child in element.children.filterIsInstance<HtmlElement>()) visit(child)
                    }
                    visit(root)
                }
                .toList()
        val style = assertNotNull(nodes.firstOrNull { it.tag == "style" }, root.toString())
        assertNull(style.attr("onload"))
        assertNull(style.attr("href"))
        assertTrue("font: bold 12px" in style.textContent(), style.textContent())
        assertTrue("letter-spacing: 1px" in style.textContent(), style.textContent())
        assertFalse("url(" in style.textContent())
        assertEquals("#p", nodes.single { it.tag == "textPath" }.attr("href"))
        assertNull(nodes.single { it.tag == "use" }.attr("href"))
        assertEquals("opacity", nodes.single { it.tag == "set" }.attr("attributeName"))
        assertEquals("10", nodes.single { it.tag == "text" }.attr("textLength"))
    }

    @Test
    fun stylesheetAndStyleAttributesAreIdempotentAndSanitized() {
        val source =
            """<svg><style onload="bad()" href="content://bad"><![CDATA[/* exported */ .label { font-family: 'A & B'; font-size: 12px; } @keyframes pulse { 0%, 50% { opacity: 0; } to { opacity: 1; } }]]></style><text class="label" style="animation: pulse 1s">Text &amp; more</text></svg>"""
        val document = assertNotNull(sanitizeSvgDocument(source))
        assertFalse("onload" in document.markup)
        assertFalse("content:" in document.markup)
        assertTrue("font-size: 12px" in document.markup)
        assertTrue(document.usesStaticSnapshot)
        assertEquals(document, sanitizeSvgDocument(document.markup))
    }

    @Test
    fun stripsExportDoctypeButRejectsEntityDeclarationsAndExternalEntities() {
        val source =
            """<!DOCTYPE svg PUBLIC "-//W3C//DTD SVG 1.1//EN" "http://www.w3.org/Graphics/SVG/1.1/DTD/svg11.dtd"><svg viewBox="0 0 20 10"><text>Export</text></svg>"""
        val document = assertNotNull(sanitizeSvgDocument(source))
        assertFalse("DOCTYPE" in document.markup)
        assertEquals(SvgViewBox(0f, 0f, 20f, 10f), document.viewBox)
        assertNull(
            sanitizeSvgDocument(
                """<!DOCTYPE svg [<!ENTITY xxe SYSTEM "file:///private">]><svg><text>&xxe;</text></svg>""",
            ),
        )
        assertNull(
            sanitizeSvgDocument(
                """<!DOCTYPE svg SYSTEM "https://bad/external.dtd"><svg>&external;</svg>""",
            ),
        )
    }

    @Test
    fun checksTotalTreeBoundsBeforeRemovingUnsupportedSubtrees() {
        assertNull(
            sanitizeSvgDocument(
                "<svg><foreignObject>" + "<g/>".repeat(20_000) + "</foreignObject></svg>",
            ),
        )
        assertNull(
            sanitizeSvgDocument(
                "<svg><foreignObject>" +
                    "<g>".repeat(130) +
                    "x" +
                    "</g>".repeat(130) +
                    "</foreignObject></svg>",
            ),
        )
        assertNull(sanitizeSvgDocument("<svg><text>" + "界".repeat(333_334) + "</text></svg>"))
    }

    @Test
    fun fontSourcesAreEmbeddedBoundedAndCannotMixRemoteSources() {
        for (src in
            listOf(
                "url(https://bad/font.woff2)",
                "url(file:///font.woff2)",
                "url(content://font)",
                "url(data:font/woff2;base64,d09GMg==), url(https://bad/font)",
                "url(data:font/woff2;base64," + "AAAA".repeat(87_382) + ")",
            )) {
            val document =
                assertNotNull(
                    sanitizeSvgDocument(
                        "<svg><style>@font-face { font-family: Bad; src: $src; }</style><text>Fallback</text></svg>",
                    ),
                )
            assertFalse("@font-face" in document.markup, document.markup.take(200))
            assertFalse(document.usesStaticSnapshot)
        }
    }

    @Test
    fun resolvesRootCssAndAbsoluteUnitsAndRejectsMalformedViewBox() {
        val document =
            assertNotNull(
                sanitizeSvgDocument(
                    """<svg width="10" height="20" style="width: 1in; height: 36pt" viewBox="0 0 2 1"/>""",
                ),
            )
        assertEquals(96f to 48f, resolveSvgIntrinsicDimensions(document))
        for ((unit, expected) in
            listOf("2.54cm" to 96f, "25.4mm" to 96f, "6pc" to 96f, "101.6q" to 96f)) {
            assertEquals(
                expected,
                assertNotNull(sanitizeSvgDocument("<svg width=\"$unit\"/>")).width,
            )
        }
        assertNull(assertNotNull(sanitizeSvgDocument("<svg viewBox=\"0 0 junk 20 10\"/>")).viewBox)
        assertEquals(
            20f to 10f,
            resolveSvgIntrinsicDimensions(
                assertNotNull(sanitizeSvgDocument("<svg width=\"50%\" viewBox=\"0 0 20 10\"/>")),
            ),
        )
    }

    @Test
    fun preservesLocalFiltersMarkersAndMotionButRemovesExternalImageSources() {
        val source =
            """<svg viewBox="0 0 40 20"><defs><filter id="shadow" filterUnits="userSpaceOnUse"><feGaussianBlur in="SourceAlpha" stdDeviation="2" result="blur"/><feOffset in="blur" dx="1" dy="2"/><feDropShadow dx="1" dy="1" stdDeviation="1" flood-color="black" flood-opacity=".5"/></filter><marker id="arrow" markerWidth="5" markerHeight="5" refX="2" refY="2" orient="auto"><path d="M0 0L4 2L0 4z"/></marker><path id="track" d="M0 0H30"/></defs><use href="#track" filter="url(#shadow)" marker-end="url(#arrow)"/><circle r="1"><animateMotion dur="1s"><mpath href="#track"/></animateMotion></circle><image href="https://bad/image.png"/><foreignObject><iframe src="file:///bad"/></foreignObject></svg>"""
        val document = assertNotNull(sanitizeSvgDocument(source))
        for (safe in
            listOf(
                "<feGaussianBlur",
                "stdDeviation=\"2\"",
                "in=\"SourceAlpha\"",
                "<feDropShadow",
                "flood-opacity=\".5\"",
                "filter=\"url(#shadow)\"",
                "marker-end=\"url(#arrow)\"",
                "<mpath",
                "href=\"#track\"",
            )) {
            assertTrue(safe in document.markup, "Lost $safe: ${document.markup}")
        }
        for (unsafe in listOf("https://", "foreignObject", "iframe", "file:")) assertFalse(
            unsafe in document.markup,
            document.markup,
        )
        assertTrue(document.markup.contains("<image"), document.markup)
        assertEquals(document, sanitizeSvgDocument(document.markup))
    }

    @Test
    fun keepsEmbeddedImageDataUrisButDropsRemoteOnes() {
        val embedded = "data:image/png;base64,iVBORw0KGgo="
        val document =
            assertNotNull(
                sanitizeSvgDocument(
                    """<svg viewBox="0 0 10 10"><image href="$embedded" width="10" height="10" preserveAspectRatio="xMidYMid meet"/><image href="https://bad/logo.png" width="10" height="10"/></svg>""",
                ),
            )
        assertTrue(document.markup.contains(embedded), document.markup)
        assertTrue(
            document.markup.contains("preserveAspectRatio=\"xMidYMid meet\""),
            document.markup,
        )
        assertFalse(document.markup.contains("https://bad"), document.markup)
        assertEquals(document, sanitizeSvgDocument(document.markup))
    }

    @Test
    fun preservesDynamicCssCombinatorsVariablesMediaAndUsesStaticSnapshot() {
        val source =
            "\uFEFF" +
                """<svg viewBox="0 0 200 60"><style>:root { --accent: #39d353; } g > rect:nth-child(2n) { fill: var(--accent); transform-origin: center; animation: wave 2s ease infinite; } @media (prefers-color-scheme: dark) { :root { --accent: #56d364; } } @keyframes wave { 0% { transform: scale(1); } 100% { transform: scale(1.1); } }</style><g><rect width="10" height="10"/><rect x="12" width="10" height="10"/></g></svg>"""
        val document = assertNotNull(sanitizeSvgDocument(source))
        assertTrue(document.usesStaticSnapshot)
        assertTrue("--accent" in document.markup, document.markup)
        assertTrue("var(--accent)" in document.markup, document.markup)
        assertTrue("nth-child(2n)" in document.markup, document.markup)
        assertTrue("@media (prefers-color-scheme: dark)" in document.markup, document.markup)
        assertTrue("@keyframes wave" in document.markup, document.markup)
        assertEquals(document, sanitizeSvgDocument(document.markup))
    }

    @Test
    fun preservesSafeForeignObjectAnimationWhileStrippingActiveContent() {
        val source =
            """<svg viewBox="0 0 400 100"><foreignObject width="400" height="100"><div xmlns="http://www.w3.org/1999/xhtml" class="banner" onclick="bad()"><style>.banner > h1 { animation: glow 2s infinite; } @keyframes glow { from { opacity: 0.5; } to { opacity: 1; } }</style><h1>Hello</h1><script>alert(1)</script><iframe src="https://bad"/><img src="https://bad/a.png"/></div></foreignObject></svg>"""
        val document = assertNotNull(sanitizeSvgDocument(source))
        assertTrue(document.usesStaticSnapshot)
        assertTrue("<foreignObject" in document.markup, document.markup)
        assertTrue("xmlns=\"http://www.w3.org/1999/xhtml\"" in document.markup, document.markup)
        assertTrue("<h1>Hello</h1>" in document.markup, document.markup)
        assertTrue("@keyframes glow" in document.markup, document.markup)
        for (unsafe in listOf("<script", "<iframe", "onclick", "https://bad")) {
            assertFalse(unsafe in document.markup, document.markup)
        }
        assertEquals(document, sanitizeSvgDocument(document.markup))
    }

    @Test
    fun acceptsUnboundXlinkPrefixAndEmptyDoctypeSubset() {
        val source =
            """<!DOCTYPE svg PUBLIC "-//W3C//DTD SVG 1.1//EN" "http://www.w3.org/Graphics/SVG/1.1/DTD/svg11.dtd" []><svg viewBox="0 0 20 20"><defs><rect id="r" width="10" height="10"/></defs><use xlink:href="#r"/></svg>"""
        val document = assertNotNull(sanitizeSvgDocument(source))
        assertEquals(SvgViewBox(0f, 0f, 20f, 20f), document.viewBox)
        assertTrue(document.markup.contains("xlink:href=\"#r\""), document.markup)
    }

    @Test
    fun readmeRelativeImagePreservesRefPathSlashes() {
        val document =
            GithubHtmlParser.parse(
                """<p><img src="docs/logo.png" alt="logo"></p>""",
                HtmlParseOptions(
                    repositoryRootUrl = "https://github.com/owner/repo",
                    readme = true,
                    ref = "refs/heads/main",
                ),
            )
        val paragraph = document.children.single() as HtmlElement
        val img = paragraph.children.single() as HtmlElement
        assertEquals(
            "https://raw.githubusercontent.com/owner/repo/refs/heads/main/docs/logo.png",
            img.attr("src"),
        )
    }

    @Test
    fun simpleMotionCanReuseOneBitmapButMixedLayersRequireFullRendering() {
        fun motion(animation: String, extra: String = "") =
            assertNotNull(
                sanitizeSvgDocument(
                    """<svg viewBox="0 0 100 100"><g><circle cx="10" cy="10" r="5"/>$animation</g>$extra</svg>""",
                ),
            )
        val rotate =
            """<animateTransform attributeName="transform" type="rotate" from="0 50 50" to="360 50 50" dur="1.5s" repeatCount="indefinite"/>"""
        val spin = assertNotNull(motion(rotate).motion)
        assertEquals(360f, spin.rotation)
        assertEquals(1500L, spin.durationMillis)
        assertEquals(.5f, spin.pivotX)
        val fade =
            """<animate attributeName="opacity" from="0" to="1" dur="500ms" repeatCount="indefinite"/>"""
        assertEquals(0f, motion(fade).motion?.startAlpha)
        assertTrue(motion(fade, "<rect width='50' height='20'/>").usesStaticSnapshot)
        assertTrue(motion(fade.replace("500ms", "0s")).usesStaticSnapshot)
        assertTrue(motion(fade.replace("indefinite", "3")).usesStaticSnapshot)
    }

    @Test
    fun offscreenGeometryCanMoveIntoTheViewportAndFiniteTextPathsDoNotLoopForever() {
        val moving = assertNotNull(sanitizeSvgDocument(
            """<svg viewBox="0 0 100 50"><circle cx="-20" cy="25" r="8">
            <animateTransform attributeName="transform" type="translate" from="0" to="100" dur="1s" repeatCount="indefinite"/>
            </circle></svg>""",
        ))
        assertNull(moving.motion)
        assertTrue("translate(50.0)" in assertNotNull(moving.timeline).markupAt(500))
        val typing = assertNotNull(sanitizeSvgDocument(
            """<svg viewBox="0 0 100 50"><path id="p" d="M0 25h0">
            <animate attributeName="d" dur="1000ms" values="M0 25h0;M0 25h100;M0 25h100;M0 25h0" keyTimes="0;.4;.8;1"/>
            </path><text fill="#123456" font-size="12"><textPath href="#p">Once</textPath></text></svg>""",
        ))
        assertNull(typing.typing)
        assertEquals(1000L, assertNotNull(typing.timeline).durationMillis)
    }
}
