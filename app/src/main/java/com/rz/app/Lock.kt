package com.rz.app

import android.content.Context
import android.text.InputType
import android.util.Base64
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.textfield.TextInputLayout
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

// قفل تنظیمات حساب: رمز برنامه، و در صورت وجود، اثر انگشت (یا قفل صفحه‌ی گوشی).
// گوشی‌هایی که اثر انگشت یا قفل زیستی ندارند، فقط با رمز برنامه کار می‌کنند.
// رمز با PBKDF2 و نمک تصادفی ذخیره می‌شود (خود رمز هیچ‌جا ذخیره نمی‌شود).
object AppLock {
    private const val ITER = 120000
    private const val UNLOCK_MS = 2 * 60 * 1000L

    @Volatile
    private var unlockedUntil = 0L

    private fun sp(c: Context) = c.applicationContext.getSharedPreferences("rz_lock", Context.MODE_PRIVATE)

    fun hasPin(c: Context): Boolean = sp(c).contains("hash")

    fun biometricAvailable(c: Context): Boolean = try {
        BiometricManager.from(c).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) ==
            BiometricManager.BIOMETRIC_SUCCESS
    } catch (e: Exception) {
        false
    }

    fun bioEnabled(c: Context): Boolean = sp(c).getBoolean("bio", false) && biometricAvailable(c)

    fun setBio(c: Context, v: Boolean) {
        sp(c).edit().putBoolean("bio", v).apply()
    }

    private fun b64(b: ByteArray): String = Base64.encodeToString(b, Base64.NO_WRAP)

    private fun derive(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, ITER, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    private fun savePin(c: Context, pin: String) {
        val salt = ByteArray(16)
        SecureRandom().nextBytes(salt)
        sp(c).edit().putString("salt", b64(salt)).putString("hash", b64(derive(pin, salt)))
            .putInt("fails", 0).putLong("lockUntil", 0L).apply()
    }

    private fun verify(c: Context, pin: String): Boolean {
        val salt = Base64.decode(sp(c).getString("salt", "") ?: "", Base64.NO_WRAP)
        val stored = Base64.decode(sp(c).getString("hash", "") ?: "", Base64.NO_WRAP)
        return MessageDigest.isEqual(derive(pin, salt), stored)
    }

    private fun lockRemainingSec(c: Context): Int {
        val left = sp(c).getLong("lockUntil", 0L) - System.currentTimeMillis()
        return if (left > 0) ((left + 999) / 1000).toInt() else 0
    }

    // بعد از هر ۵ تلاش اشتباه، مدتی قفل می‌شود (۳۰ ثانیه، بعد ۶۰ و ...، حداکثر ۱۰ دقیقه)
    private fun registerFail(c: Context) {
        val fails = sp(c).getInt("fails", 0) + 1
        val e = sp(c).edit().putInt("fails", fails)
        if (fails % 5 == 0) {
            val level = (fails / 5 - 1).coerceAtMost(5)
            val ms = minOf(600000L, 30000L * (1L shl level))
            e.putLong("lockUntil", System.currentTimeMillis() + ms)
        }
        e.apply()
    }

    private fun registerSuccess(c: Context) {
        sp(c).edit().putInt("fails", 0).putLong("lockUntil", 0L).apply()
        unlockedUntil = System.currentTimeMillis() + UNLOCK_MS
    }

    // پیش از کارهای حساس صدا زده می‌شود. onOk فقط بعد از تایید هویت اجرا می‌شود.
    fun require(a: AppCompatActivity, reason: String, onOk: () -> Unit) {
        if (System.currentTimeMillis() < unlockedUntil) {
            onOk()
            return
        }
        when {
            !hasPin(a) -> showSetPin(a, "تعیین رمز تنظیمات حساب", onOk)
            bioEnabled(a) -> askBiometric(a, reason, onOk)
            else -> askPin(a, reason, onOk)
        }
    }

    // تغییر رمز (بعد از تایید هویت)
    fun changePin(a: AppCompatActivity, onDone: () -> Unit) {
        require(a, "برای تغییر رمز، هویتت را تایید کن") {
            showSetPin(a, "رمز جدید", onDone)
        }
    }

    private fun askBiometric(a: AppCompatActivity, reason: String, onOk: () -> Unit) {
        val prompt = BiometricPrompt(
            a, ContextCompat.getMainExecutor(a),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    registerSuccess(a)
                    onOk()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                        errorCode == BiometricPrompt.ERROR_CANCELED
                    ) return
                    askPin(a, reason, onOk)   // دکمه‌ی «استفاده از رمز» یا خطای حسگر
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("تایید هویت")
            .setSubtitle(reason)
            .setNegativeButtonText("استفاده از رمز")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
            .build()
        prompt.authenticate(info)
    }

    private fun askPin(a: AppCompatActivity, reason: String, onOk: () -> Unit) {
        val p = a.pal()
        val box = LinearLayout(a)
        box.orientation = LinearLayout.VERTICAL
        box.layoutDirection = View.LAYOUT_DIRECTION_RTL
        box.setPadding(a.dp(24), a.dp(8), a.dp(24), 0)
        box.addView(a.label(R.style.Text_BodyMedium, reason, p.onSurfaceVariant), a.lp(MATCH, WRAP, b = 12))
        val f = a.textField("رمز", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, ltr = true)
        f.til.endIconMode = TextInputLayout.END_ICON_PASSWORD_TOGGLE
        f.et.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        box.addView(f.til, a.lp(MATCH, WRAP))
        val err = ErrorBanner(a)
        box.addView(err.view, a.lp(MATCH, WRAP, t = 8))

        val dlg = MaterialAlertDialogBuilder(a)
            .setTitle("رمز تنظیمات حساب")
            .setView(box)
            .setPositiveButton("تایید", null)
            .setNegativeButton("لغو", null)
            .create()
        dlg.window?.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        dlg.setOnShowListener {
            dlg.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val wait = lockRemainingSec(a)
                if (wait > 0) {
                    err.show("به‌خاطر تلاش‌های اشتباه، " + toFa("$wait") + " ثانیه صبر کن")
                    return@setOnClickListener
                }
                if (verify(a, f.et.text.toString())) {
                    registerSuccess(a)
                    dlg.dismiss()
                    onOk()
                } else {
                    registerFail(a)
                    val w2 = lockRemainingSec(a)
                    err.show(
                        if (w2 > 0) "رمز اشتباه است. " + toFa("$w2") + " ثانیه صبر کن"
                        else "رمز اشتباه است"
                    )
                    f.et.setText("")
                }
            }
        }
        dlg.show()
    }

    private fun showSetPin(a: AppCompatActivity, title: String, onOk: () -> Unit) {
        val p = a.pal()
        val box = LinearLayout(a)
        box.orientation = LinearLayout.VERTICAL
        box.layoutDirection = View.LAYOUT_DIRECTION_RTL
        box.setPadding(a.dp(24), a.dp(8), a.dp(24), 0)
        box.addView(
            a.label(
                R.style.Text_BodyMedium,
                "این رمز برای کارهای حساس (خروج از حساب، مدیریت کاربران، پشتیبان‌گیری) پرسیده می‌شود. حداقل ۴ حرف یا رقم.",
                p.onSurfaceVariant
            ),
            a.lp(MATCH, WRAP, b = 12)
        )
        val type = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        val f1 = a.textField("رمز", type, ltr = true)
        f1.til.endIconMode = TextInputLayout.END_ICON_PASSWORD_TOGGLE
        val f2 = a.textField("تکرار رمز", type, ltr = true)
        f2.til.endIconMode = TextInputLayout.END_ICON_PASSWORD_TOGGLE
        f1.et.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        f2.et.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        box.addView(f1.til, a.lp(MATCH, WRAP))
        box.addView(f2.til, a.lp(MATCH, WRAP, t = 8))

        var bioSwitch: MaterialSwitch? = null
        if (biometricAvailable(a)) {
            val row = LinearLayout(a)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = android.view.Gravity.CENTER_VERTICAL
            row.addView(a.label(R.style.Text_BodyMedium, "ورود با اثر انگشت یا قفل زیستی گوشی", p.onSurface), a.lp(0, WRAP, 1f))
            val sw = MaterialSwitch(a)
            sw.isChecked = true
            row.addView(sw)
            bioSwitch = sw
            box.addView(row, a.lp(MATCH, WRAP, t = 12))
        } else {
            box.addView(
                a.label(R.style.Text_BodySmall, "این گوشی اثر انگشت یا قفل زیستی فعال ندارد؛ فقط با رمز کار می‌کند.", p.onSurfaceVariant),
                a.lp(MATCH, WRAP, t = 12)
            )
        }
        val err = ErrorBanner(a)
        box.addView(err.view, a.lp(MATCH, WRAP, t = 8))

        val dlg = MaterialAlertDialogBuilder(a)
            .setTitle(title)
            .setView(box)
            .setPositiveButton("ذخیره", null)
            .setNegativeButton("لغو", null)
            .create()
        dlg.window?.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        dlg.setOnShowListener {
            dlg.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val a1 = f1.et.text.toString()
                val a2 = f2.et.text.toString()
                when {
                    a1.length < 4 -> err.show("رمز باید حداقل ۴ حرف یا رقم باشد")
                    a1 != a2 -> err.show("رمز و تکرارش یکی نیست")
                    else -> {
                        savePin(a, a1)
                        setBio(a, bioSwitch?.isChecked ?: false)
                        registerSuccess(a)
                        dlg.dismiss()
                        onOk()
                    }
                }
            }
        }
        dlg.show()
    }
}
