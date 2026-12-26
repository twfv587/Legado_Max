package io.legado.app.ui.welcome

import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.postDelayed
import io.legado.app.base.BaseActivity
import io.legado.app.constant.PreferKey
import io.legado.app.constant.Theme
import io.legado.app.data.appDb
import io.legado.app.databinding.ActivityWelcomeBinding
import io.legado.app.help.config.AppConfig
import io.legado.app.help.config.ThemeConfig
import io.legado.app.lib.theme.accentColor
import io.legado.app.lib.theme.backgroundColor
import io.legado.app.ui.book.read.ReadBookActivity
import io.legado.app.ui.main.MainActivity
import io.legado.app.utils.BitmapUtils
import io.legado.app.utils.fullScreen
import io.legado.app.utils.getPrefBoolean
import io.legado.app.utils.getPrefInt
import io.legado.app.utils.getPrefString
import io.legado.app.utils.setStatusBarColorAuto
import io.legado.app.utils.startActivity
import io.legado.app.utils.viewbindingdelegate.viewBinding
import io.legado.app.utils.visible
import io.legado.app.utils.windowSize

open class WelcomeActivity : BaseActivity<ActivityWelcomeBinding>() {

    override val binding by viewBinding(ActivityWelcomeBinding::inflate)

    private var splashAnimator: AnimatorSet? = null

    override fun onActivityCreated(savedInstanceState: Bundle?) {
        if (intent.flags and Intent.FLAG_ACTIVITY_BROUGHT_TO_FRONT != 0) {
            // 避免从桌面启动程序后，会重新实例化入口类的activity
            finish()
        } else {
            val welcomeShowTime = getPrefInt(PreferKey.welcomeShowTime, 2600)
            if (welcomeShowTime == 0) {
                startMainActivity()
            } else {
                binding.root.postDelayed(maxOf(welcomeShowTime, 2600).toLong()) { startMainActivity() }
            }
        }
        binding.vwTitleLine.setBackgroundColor(accentColor)
        startSplashAnimation()
    }

    private fun startSplashAnimation() {
        val views = listOf(binding.tvLegado, binding.ivBook, binding.tvGzh, binding.splashProgress, binding.tvSplashCaption)
        views.forEach {
            it.alpha = 0f
            it.translationY = 18f
        }
        binding.ivBook.scaleX = 0.82f
        binding.ivBook.scaleY = 0.82f
        binding.splashProgress.pivotX = 0f
        binding.splashProgress.scaleX = 0f

        val brand = AnimatorSet().apply {
            playTogether(
                ObjectAnimator.ofFloat(binding.tvLegado, View.ALPHA, 0f, 1f),
                ObjectAnimator.ofFloat(binding.tvLegado, View.TRANSLATION_Y, 18f, 0f)
            )
            startDelay = 360L
            duration = 720L
        }
        val logo = AnimatorSet().apply {
            playTogether(
                ObjectAnimator.ofFloat(binding.ivBook, View.ALPHA, 0f, 1f),
                ObjectAnimator.ofFloat(binding.ivBook, View.SCALE_X, 0.82f, 1f),
                ObjectAnimator.ofFloat(binding.ivBook, View.SCALE_Y, 0.82f, 1f),
                ObjectAnimator.ofFloat(binding.ivBook, View.TRANSLATION_Y, 18f, 0f)
            )
            startDelay = 180L
            duration = 900L
            interpolator = DecelerateInterpolator()
        }
        val tagline = AnimatorSet().apply {
            playTogether(
                ObjectAnimator.ofFloat(binding.tvGzh, View.ALPHA, 0f, 1f),
                ObjectAnimator.ofFloat(binding.tvGzh, View.TRANSLATION_Y, 18f, 0f)
            )
            startDelay = 1120L
            duration = 650L
        }
        val caption = AnimatorSet().apply {
            playTogether(
                ObjectAnimator.ofFloat(binding.tvSplashCaption, View.ALPHA, 0f, 1f),
                ObjectAnimator.ofFloat(binding.tvSplashCaption, View.TRANSLATION_Y, 18f, 0f)
            )
            startDelay = 1480L
            duration = 650L
        }
        val progress = ObjectAnimator.ofFloat(binding.splashProgress, View.SCALE_X, 0f, 1f).apply {
            startDelay = 650L
            duration = 1900L
        }
        splashAnimator = AnimatorSet().apply {
            playTogether(brand, logo, tagline, caption, progress)
            start()
        }
    }

    override fun onDestroy() {
        splashAnimator?.cancel()
        splashAnimator = null
        super.onDestroy()
    }

    override fun setupSystemBar() {
        fullScreen()
        setStatusBarColorAuto(backgroundColor, true, fullScreen)
        upNavigationBarColor()
    }

    override fun upBackgroundImage() {
        if (getPrefBoolean(PreferKey.customWelcome)) {
            binding.splashGlow.visibility = View.GONE
            binding.splashProgress.visibility = View.GONE
            binding.tvSplashCaption.visibility = View.GONE
            kotlin.runCatching {
                when (ThemeConfig.getTheme()) {
                    Theme.Dark -> {
                        getPrefString(PreferKey.welcomeImageDark)?.let { path ->
                            if (path.endsWith(".9.png")) {
                                BitmapUtils.decodeNinePatchDrawable(path)?.let {
                                    window.decorView.background = it
                                }
                            } else {
                                val size = windowManager.windowSize
                                BitmapUtils.decodeBitmap(path, size.widthPixels, size.heightPixels)?.let {
                                    window.decorView.background = it.toDrawable(resources)
                                }
                            }
                        }
                        binding.tvLegado.visible(AppConfig.welcomeShowTextDark)
                        binding.ivBook.visible(AppConfig.welcomeShowIconDark)
                        binding.tvGzh.visible(AppConfig.welcomeShowTextDark)
                        return
                    }
                    else -> {
                        getPrefString(PreferKey.welcomeImage)?.let { path ->
                            if (path.endsWith(".9.png")) {
                                BitmapUtils.decodeNinePatchDrawable(path)?.let {
                                    window.decorView.background = it
                                }
                            } else {
                                val size = windowManager.windowSize
                                BitmapUtils.decodeBitmap(path, size.widthPixels, size.heightPixels)?.let {
                                    window.decorView.background = it.toDrawable(resources)
                                }
                            }
                        }
                        binding.tvLegado.visible(AppConfig.welcomeShowText)
                        binding.ivBook.visible(AppConfig.welcomeShowIcon)
                        binding.tvGzh.visible(AppConfig.welcomeShowText)
                        return
                    }
                }
            }
        }
        super.upBackgroundImage()
    }

    private fun startMainActivity() {
        startActivity<MainActivity>()
        if (getPrefBoolean(PreferKey.defaultToRead) && appDb.bookDao.lastReadBook != null) {
            startActivity<ReadBookActivity>()
        }
        finish()
    }

}

class Launcher1 : WelcomeActivity()
class Launcher2 : WelcomeActivity()
class Launcher3 : WelcomeActivity()
class Launcher4 : WelcomeActivity()
class Launcher5 : WelcomeActivity()
class Launcher6 : WelcomeActivity()
class Launcher7 : WelcomeActivity()
class Launcher8 : WelcomeActivity()
class Launcher9 : WelcomeActivity()
class Launcher10 : WelcomeActivity()
class Launcher11 : WelcomeActivity()
class Launcher12 : WelcomeActivity()
class Launcher13 : WelcomeActivity()