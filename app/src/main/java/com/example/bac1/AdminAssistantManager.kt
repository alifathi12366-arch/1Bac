package com.example.bac1

import android.content.Context
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions

object AdminAssistantManager {

    const val PERM_GAMES = "perm_games"
    const val PERM_EXAMS = "perm_exams"
    const val PERM_QBANK = "perm_qbank"
    const val PERM_LOGS = "perm_logs"

    val ALL_PERMISSIONS = listOf(
        PERM_GAMES to "إضافة وإدارة الألعاب",
        PERM_EXAMS to "إضافة الامتحانات والواجبات",
        PERM_QBANK to "إدارة بنك الأسئلة والمحتوى",
        PERM_LOGS to "نشر أخبار وتنبيهات للطلاب"
    )

    data class AssistantAccount(
        val code: String,
        val name: String,
        val permissions: Set<String>,
        val active: Boolean = true
    )

    private const val PREFS_NAME = "bac1_prefs"
    private const val KEY_ASSISTANT_CODE = "assistant_admin_code"
    private const val KEY_ASSISTANT_NAME = "assistant_admin_name"
    private const val KEY_ASSISTANT_PERMS = "assistant_admin_perms"
    private const val KEY_IS_ASSISTANT = "is_assistant_admin"

    private fun db() = FirebaseFirestore.getInstance()

    fun addOrUpdateAssistant(
        name: String,
        code: String,
        permissions: Set<String>,
        onResult: (ok: Boolean, msg: String) -> Unit
    ) {
        val cleanName = name.trim()
        val cleanCode = code.trim().uppercase()
        if (cleanName.isEmpty()) {
            onResult(false, "اكتب اسم المساعد")
            return
        }
        if (cleanCode.length < 4) {
            onResult(false, "اكتب كود من 4 حروف أو أرقام على الأقل")
            return
        }

        val payload = mapOf(
            "code" to cleanCode,
            "name" to cleanName,
            "permissions" to permissions.toList(),
            "active" to true,
            "updatedAt" to System.currentTimeMillis()
        )

        db().collection("admin_assistants").document(cleanCode)
            .set(payload)
            .addOnSuccessListener { onResult(true, "تم حفظ المساعد \"$cleanName\" وصلاحياته ✅") }
            .addOnFailureListener { onResult(false, "تعذّر حفظ المساعد: ${it.message}") }
    }

    fun removeAssistant(code: String, onResult: (ok: Boolean, msg: String) -> Unit) {
        val cleanCode = code.trim().uppercase()
        if (cleanCode.isEmpty()) {
            onResult(false, "الكود غير صالح")
            return
        }
        db().collection("admin_assistants").document(cleanCode)
            .delete()
            .addOnSuccessListener { onResult(true, "تم إخراج المساعد من صفحة الأدمن ✅") }
            .addOnFailureListener { onResult(false, "تعذّر إخراج المساعد: ${it.message}") }
    }

    fun listAssistants(onResult: (List<AssistantAccount>) -> Unit) {
        db().collection("admin_assistants").get()
            .addOnSuccessListener { snap ->
                val list = snap.documents.mapNotNull { doc ->
                    val active = doc.getBoolean("active") ?: true
                    if (!active) return@mapNotNull null
                    val code = doc.getString("code")?.trim()?.uppercase() ?: doc.id.uppercase()
                    val name = doc.getString("name")?.trim().orEmpty()
                    val perms = (doc.get("permissions") as? List<*>)
                        ?.mapNotNull { it as? String }
                        ?.toSet()
                        .orEmpty()
                    if (name.isEmpty()) null else AssistantAccount(code, name, perms, active)
                }
                onResult(list)
            }
            .addOnFailureListener { onResult(emptyList()) }
    }

    fun signInAssistant(
        ctx: Context,
        nameInput: String,
        codeInput: String,
        onResult: (ok: Boolean, msg: String, account: AssistantAccount?) -> Unit
    ) {
        val cleanName = nameInput.trim()
        val cleanCode = codeInput.trim().uppercase()
        if (cleanName.isEmpty() || cleanCode.isEmpty()) {
            onResult(false, "اكتب الاسم والكود معاً", null)
            return
        }

        db().collection("admin_assistants").document(cleanCode).get()
            .addOnSuccessListener { doc ->
                val active = doc.getBoolean("active") ?: false
                if (!doc.exists() || !active) {
                    clearSession(ctx)
                    onResult(false, "الكود غير صحيح أو تم إخراجك من الأدمن", null)
                    return@addOnSuccessListener
                }
                val savedName = doc.getString("name")?.trim().orEmpty()
                if (savedName.isNotEmpty() && !savedName.equals(cleanName, ignoreCase = true)) {
                    onResult(false, "الاسم لا يطابق الكود المسجل", null)
                    return@addOnSuccessListener
                }
                val perms = (doc.get("permissions") as? List<*>)
                    ?.mapNotNull { it as? String }
                    ?.toSet()
                    .orEmpty()
                val acc = AssistantAccount(cleanCode, savedName.ifEmpty { cleanName }, perms, true)
                saveSession(ctx, acc)
                onResult(true, "أهلاً ${acc.name} ✅", acc)
            }
            .addOnFailureListener {
                onResult(false, "تعذّر التحقق من الكود، تحقق من الإنترنت", null)
            }
    }

    fun saveSession(ctx: Context, acc: AssistantAccount) {
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_IS_ASSISTANT, true)
            .putString(KEY_ASSISTANT_CODE, acc.code)
            .putString(KEY_ASSISTANT_NAME, acc.name)
            .putStringSet(KEY_ASSISTANT_PERMS, acc.permissions)
            .apply()
    }

    fun clearSession(ctx: Context) {
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_IS_ASSISTANT, false)
            .remove(KEY_ASSISTANT_CODE)
            .remove(KEY_ASSISTANT_NAME)
            .remove(KEY_ASSISTANT_PERMS)
            .apply()
    }

    fun isAssistantSession(ctx: Context): Boolean {
        return ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_IS_ASSISTANT, false)
    }

    fun cachedPermissions(ctx: Context): Set<String> {
        return ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getStringSet(KEY_ASSISTANT_PERMS, emptySet())
            ?.toSet()
            .orEmpty()
    }

    fun cachedAssistantName(ctx: Context): String {
        return ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ASSISTANT_NAME, "")
            .orEmpty()
    }

    fun refreshCurrentSession(ctx: Context, onChecked: (allowed: Boolean, perms: Set<String>) -> Unit) {
        if (!isAssistantSession(ctx)) {
            onChecked(true, ALL_PERMISSIONS.map { it.first }.toSet())
            return
        }
        val code = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ASSISTANT_CODE, "")?.trim()?.uppercase().orEmpty()
        if (code.isEmpty()) {
            clearSession(ctx)
            onChecked(false, emptySet())
            return
        }
        db().collection("admin_assistants").document(code).get()
            .addOnSuccessListener { doc ->
                val active = doc.getBoolean("active") ?: false
                if (!doc.exists() || !active) {
                    clearSession(ctx)
                    onChecked(false, emptySet())
                } else {
                    val perms = (doc.get("permissions") as? List<*>)
                        ?.mapNotNull { it as? String }
                        ?.toSet()
                        .orEmpty()
                    val name = doc.getString("name")?.trim().orEmpty().ifEmpty { cachedAssistantName(ctx) }
                    saveSession(ctx, AssistantAccount(code, name, perms, true))
                    onChecked(true, perms)
                }
            }
            .addOnFailureListener {
                onChecked(true, cachedPermissions(ctx))
            }
    }
}
