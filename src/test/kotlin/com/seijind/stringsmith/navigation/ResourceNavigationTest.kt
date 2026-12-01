package com.seijind.stringsmith.navigation

import com.intellij.openapi.util.TextRange
import com.intellij.psi.xml.XmlAttributeValue
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.seijind.stringsmith.extract.ResourceKey
import com.seijind.stringsmith.extract.ResourceType
import com.seijind.stringsmith.inspections.StringsXmlFileFilter

class ResourceNavigationTest : BasePlatformTestCase() {

    private val defaultXml = """
        <resources>
            <string name="title">Title</string>
            <plurals name="items">
                <item quantity="one">%d item</item>
                <item quantity="other">%d items</item>
            </plurals>
            <string-array name="planets">
                <item>Mercury</item>
            </string-array>
        </resources>
    """.trimIndent()

    /** Key resolved under `<caret>` in a strings.xml added at [path]. */
    private fun keyAtCaret(path: String, content: String): ResourceKey? {
        val caret = content.indexOf("<caret>")
        val vf = myFixture.addFileToProject(path, content.replace("<caret>", "")).virtualFile
        myFixture.configureFromExistingVirtualFile(vf)
        return StringsXmlFileFilter.keyAt(myFixture.file.findElementAt(caret)!!)
    }

    private fun usageLines(key: ResourceKey): List<String> =
        StringResourceUsageFinder.findUsages(project, key).map { item ->
            val element = item.navigationElement
            val doc = myFixture.getDocument(element.containingFile)
            val line = doc.getLineNumber(element.textRange.startOffset)
            doc.getText(TextRange(doc.getLineStartOffset(line), doc.getLineEndOffset(line))).trim()
        }

    // ---- keyAt ----

    fun testKeyAtString() {
        assertEquals(ResourceKey(ResourceType.STRING, "title"), keyAtCaret("res/values/strings.xml", """<resources><string name="ti<caret>tle">T</string></resources>"""))
    }

    fun testKeyAtPlurals() {
        val content = """<resources><plurals name="it<caret>ems"><item quantity="one">%d item</item></plurals></resources>"""
        assertEquals(ResourceKey(ResourceType.PLURALS, "items"), keyAtCaret("res/values/strings.xml", content))
    }

    fun testKeyAtStringArray() {
        val content = """<resources><string-array name="pla<caret>nets"><item>Mercury</item></string-array></resources>"""
        assertEquals(ResourceKey(ResourceType.STRING_ARRAY, "planets"), keyAtCaret("res/values/strings.xml", content))
    }

    fun testKeyAtIgnoresPluralItemsAndOtherTags() {
        val item = """<resources><plurals name="items"><item quant<caret>ity="one">%d item</item></plurals></resources>"""
        assertNull(keyAtCaret("res/values/strings.xml", item))
        val dimen = """<resources><dimen name="pad<caret>ding">8dp</dimen></resources>"""
        assertNull(keyAtCaret("res/values-de/strings.xml", dimen))
    }

    // ---- usages ----

    fun testPluralsUsagesFindAndroidAndCmpReferencesOnly() {
        myFixture.addFileToProject("res/values/strings.xml", defaultXml)
        myFixture.addFileToProject(
            "src/Screen.kt",
            """
            fun show(resources: Resources) {
                val a = resources.getQuantityString(R.plurals.items, 2, 2)
                val b = pluralStringResource(Res.plurals.items, 2, 2)
                val c = getString(R.string.items)
            }
            """.trimIndent()
        )
        val lines = usageLines(ResourceKey(ResourceType.PLURALS, "items"))
        assertEquals(
            listOf("val a = resources.getQuantityString(R.plurals.items, 2, 2)", "val b = pluralStringResource(Res.plurals.items, 2, 2)"),
            lines
        )
    }

    fun testStringArrayUsagesIncludeXmlArrayReference() {
        myFixture.addFileToProject("res/values/strings.xml", defaultXml)
        myFixture.addFileToProject("src/Planets.kt", """fun planets(res: Resources) = res.getStringArray(R.array.planets)""")
        myFixture.addFileToProject(
            "res/xml/prefs.xml",
            """<PreferenceScreen xmlns:android="http://schemas.android.com/apk/res/android"><ListPreference android:entries="@array/planets" /></PreferenceScreen>"""
        )
        val lines = usageLines(ResourceKey(ResourceType.STRING_ARRAY, "planets"))
        assertEquals(2, lines.size)
        assertTrue(lines.any { it.contains("R.array.planets") })
        assertTrue(lines.any { it.contains("@array/planets") })
    }

    fun testStringUsagesDoNotIncludePluralsWithSameName() {
        myFixture.addFileToProject("src/Screen.kt", """fun f() { val a = R.plurals.title; val b = R.string.title }""")
        val lines = usageLines(ResourceKey(ResourceType.STRING, "title"))
        assertEquals(1, lines.size)
    }

    // ---- CMP locale navigation ----

    fun testCtrlClickOnCmpPluralsJumpsToOtherLocales() {
        myFixture.addFileToProject(
            "composeApp/src/commonMain/composeResources/values-de/strings.xml",
            """<resources><plurals name="items"><item quantity="other">%d Dinge</item></plurals></resources>"""
        )
        val content = """<resources><plurals name="it<caret>ems"><item quantity="other">%d items</item></plurals></resources>"""
        val caret = content.indexOf("<caret>")
        val vf = myFixture.addFileToProject(
            "composeApp/src/commonMain/composeResources/values/strings.xml",
            content.replace("<caret>", "")
        ).virtualFile
        myFixture.configureFromExistingVirtualFile(vf)

        val targets = StringLocaleGotoHandler().getGotoDeclarationTargets(myFixture.file.findElementAt(caret), caret, myFixture.editor)
        assertNotNull(targets)
        assertEquals(1, targets!!.size)
        val target = targets[0] as XmlAttributeValue
        assertEquals("items", target.value)
        assertEquals("values-de", target.containingFile.virtualFile.parent.name)
    }
}
