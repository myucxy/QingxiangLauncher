package com.qingxiang.launcher.core.call

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class VCardContactParserTest {

    @Test
    fun parsesStandardVCard3WithChineseNameAndPhone() {
        val vcf = """
            BEGIN:VCARD
            VERSION:3.0
            FN:大儿子
            TEL;TYPE=CELL:+86 138-0013-8000
            END:VCARD
        """.trimIndent()

        val parsed = VCardContactParser.parse(vcf)
        assertNotNull(parsed)
        assertEquals("大儿子", parsed!!.displayName)
        assertEquals("13800138000", parsed.phoneNumber)
    }

    @Test
    fun parsesQuotedPrintableUtf8VCard21FromChineseContactsApp() {
        // "=E5=A4=A7=E5=84=BF=E5=AD=90" is UTF-8 for "大儿子"
        val vcf = """
            BEGIN:VCARD
            VERSION:2.1
            N;CHARSET=UTF-8;ENCODING=QUOTED-PRINTABLE:;=E5=A4=A7=E5=84=BF=
            =E5=AD=90;;;
            FN;CHARSET=UTF-8;ENCODING=QUOTED-PRINTABLE:=E5=A4=A7=E5=84=BF=E5=AD=90
            TEL;CELL:139 1234 5678
            END:VCARD
        """.trimIndent()

        val parsed = VCardContactParser.parse(vcf)
        assertNotNull(parsed)
        assertEquals("大儿子", parsed!!.displayName)
        assertEquals("13912345678", parsed.phoneNumber)
    }

    @Test
    fun skipsBase64PhotoEndingWithEqualsWithoutCorruptingNextTelLine() {
        val vcf = """
            BEGIN:VCARD
            VERSION:3.0
            item1.FN:二闺女
            PHOTO;ENCODING=b;TYPE=JPEG:/9j/4AAQSkZJRgABAQ==
             AAAA/9k=
            item1.TEL;TYPE=CELL:+86 137-6666-8888
            END:VCARD
            BEGIN:VCARD
            VERSION:3.0
            FN:不相关的第二个人
            TEL;CELL:18800001111
            END:VCARD
        """.trimIndent()

        val parsed = VCardContactParser.parse(vcf)
        assertNotNull(parsed)
        assertEquals("二闺女", parsed!!.displayName)
        assertEquals("13766668888", parsed.phoneNumber)
    }

    @Test
    fun returnsNullForBlankOrInvalidVCard() {
        assertNull(VCardContactParser.parse(""))
        assertNull(VCardContactParser.parse("BEGIN:VCARD\nVERSION:3.0\nEND:VCARD"))
    }
}
