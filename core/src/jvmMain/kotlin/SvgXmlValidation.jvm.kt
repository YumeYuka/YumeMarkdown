/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.core

import java.io.StringReader
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.SAXParseException
import org.xml.sax.helpers.DefaultHandler

private val SaxFactoryLocal = object : ThreadLocal<SAXParserFactory>() {
    override fun initialValue(): SAXParserFactory =
        SAXParserFactory.newInstance().apply {
            isNamespaceAware = true
            isValidating = false
        }
}

internal actual fun isWellFormedSvgXml(source: String): Boolean = runCatching {
    val handler =
        object : DefaultHandler() {
            private var depth = 0
            private var count = 0

            // The caller removes allowed export declarations and rejects remaining DTDs.
            override fun resolveEntity(publicId: String?, systemId: String?): InputSource =
                InputSource(StringReader(""))

            override fun startElement(
                uri: String?,
                localName: String?,
                qName: String?,
                attributes: Attributes?,
            ) {
                if (++count > MaxSvgNodes || ++depth > MaxSvgDepth + 1) {
                    throw SAXException("SVG tree limit exceeded")
                }
            }

            override fun endElement(uri: String?, localName: String?, qName: String?) {
                depth--
            }

            override fun error(exception: SAXParseException) {
                throw exception
            }

            override fun fatalError(exception: SAXParseException) {
                throw exception
            }
        }
    SaxFactoryLocal.get().newSAXParser().parse(InputSource(StringReader(source)), handler)
    true
}.getOrDefault(false)
