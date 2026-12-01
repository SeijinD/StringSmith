package com.seijind.stringsmith.inspections

import com.intellij.codeInspection.InspectionManager
import com.intellij.codeInspection.LocalInspectionTool
import com.intellij.codeInspection.ProblemDescriptor
import com.intellij.codeInspection.ProblemHighlightType
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiFile
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.search.UsageSearchContext
import com.intellij.psi.util.PsiModificationTracker
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.psi.xml.XmlTag
import com.seijind.stringsmith.StringSmithBundle
import com.seijind.stringsmith.extract.KeyReferences
import com.seijind.stringsmith.extract.ResourceKey
import com.seijind.stringsmith.extract.ResourceType
import java.util.concurrent.ConcurrentHashMap
import kotlin.experimental.or

class UnusedStringResourceInspection : LocalInspectionTool() {

    // Memoize per-key verdicts; drop the cache on any project PSI change so results never go stale.
    @Volatile private var cacheModCount: Long = -1L
    private val refCache = ConcurrentHashMap<ResourceKey, Boolean>()

    override fun checkFile(file: PsiFile, manager: InspectionManager, isOnTheFly: Boolean): Array<ProblemDescriptor>? {
        if (!StringsXmlFileFilter.isStringsXml(file)) return null

        val tags = PsiTreeUtil.findChildrenOfType(file, XmlTag::class.java)
            .filter { ResourceType.ofTag(it.name) != null && it.getAttributeValue("name") != null }
        if (tags.isEmpty()) return null

        val scope = GlobalSearchScope.projectScope(file.project)

        val modCount = PsiModificationTracker.getInstance(file.project).modificationCount
        if (modCount != cacheModCount) {
            synchronized(this) {
                if (modCount != cacheModCount) {
                    refCache.clear()
                    cacheModCount = modCount
                }
            }
        }

        val problems = mutableListOf<ProblemDescriptor>()
        for (tag in tags) {
            // Each uncached key triggers a project-wide word search; bail out promptly when the daemon
            // cancels (e.g. the user keeps typing) instead of grinding through every remaining key.
            ProgressManager.checkCanceled()
            val type = ResourceType.ofTag(tag.name) ?: continue
            val key = ResourceKey(type, tag.getAttributeValue("name") ?: continue)
            if (refCache.computeIfAbsent(key) { isReferencedAnywhere(file.project, scope, it) }) continue
            val nameAttr = tag.getAttribute("name") ?: continue
            problems.add(
                manager.createProblemDescriptor(
                    nameAttr.valueElement ?: nameAttr,
                    StringSmithBundle.message(
                        "inspection.unusedString.message",
                        key.name,
                        type.prefixes.joinToString(", ") { it + key.name }
                    ),
                    true,
                    emptyArray(),
                    ProblemHighlightType.LIKE_UNUSED_SYMBOL
                )
            )
        }
        return problems.toTypedArray()
    }

    private fun isReferencedAnywhere(project: Project, scope: GlobalSearchScope, key: ResourceKey): Boolean {
        var found = false
        KeyReferences.forEach(
            project, scope, key.name, key.type.prefixes,
            UsageSearchContext.IN_CODE or UsageSearchContext.IN_FOREIGN_LANGUAGES or UsageSearchContext.IN_STRINGS
        ) { _, _ ->
            found = true
            false
        }
        return found
    }
}
