package com.seijind.stringsmith.inspections

import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.psi.xml.XmlAttribute
import com.intellij.psi.xml.XmlAttributeValue
import com.intellij.psi.xml.XmlFile
import com.intellij.psi.xml.XmlTag
import com.seijind.stringsmith.extract.ResourceKey
import com.seijind.stringsmith.extract.ResourceType

object StringsXmlFileFilter {

    fun isStringsXml(file: PsiFile): Boolean {
        if (file !is XmlFile) return false
        if (file.name != "strings.xml") return false
        val parentName = file.virtualFile?.parent?.name ?: return false
        return parentName == "values" || parentName.startsWith("values-")
    }

    /** Key when [element] sits on the `name` attribute of a `<string>`, `<plurals>` or `<string-array>`, else null. */
    fun keyAt(element: PsiElement): ResourceKey? {
        val attrValue = PsiTreeUtil.getParentOfType(element, XmlAttributeValue::class.java, false) ?: return null
        val attr = attrValue.parent as? XmlAttribute ?: return null
        if (attr.name != "name") return null
        val tag = PsiTreeUtil.getParentOfType(attr, XmlTag::class.java) ?: return null
        val type = ResourceType.ofTag(tag.name) ?: return null
        val name = attr.value?.takeIf { it.isNotEmpty() } ?: return null
        return ResourceKey(type, name)
    }
}
