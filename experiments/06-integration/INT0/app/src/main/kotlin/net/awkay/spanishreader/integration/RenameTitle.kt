package net.awkay.spanishreader.integration

import net.awkay.spanishreader.integration.core.userdb.DocumentTitleRules

/**
 * The UI-side validation for a rename draft.
 *
 * It is not a copy of the contract: it delegates to
 * [DocumentTitleRules], the same helper
 * [net.awkay.spanishreader.integration.core.userdb.UserRepository.renameDocument] uses,
 * so Save is disabled for exactly the values the writer would reject.
 */
fun renameTitleProblem(draft: String): String? = DocumentTitleRules.problem(draft)
