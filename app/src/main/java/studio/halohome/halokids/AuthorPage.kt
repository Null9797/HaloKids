package studio.halohome.halokids

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.view.Gravity
import android.widget.ImageView
import java.util.concurrent.Executors

private const val AUTHOR_EMAIL = "1227888560@qq.com"

internal fun HomeActivity.authorPage() {
    titleBlock("打赏与联系")
    val size = guardianSizing
    val controlsSpace = if (size.shortLandscape) 182 else if (size.landscape) 206 else 190
    val codeSize =
        minOf(
            196,
            (contentDp - 4 * size.inset - size.gutter) / 2,
            (size.available - controlsSpace).coerceAtLeast(104),
        )
    sheet.putAlignedCards(
        paymentCard("微信收款码", R.drawable.author_pay_wechat, codeSize, mint),
        paymentCard("支付宝收款码", R.drawable.author_pay_alipay, codeSize, sky),
        size.gutter,
    )
    sheet.gap(size.gutter)
    sheet.put(panel(white, 23, size.inset).apply {
        val detail = col().apply {
            put(parentText("联系作者", ParentText.SECTION).heading().apply { textSize = size.sectionSize.toFloat() })
            gap(4)
            put(label("查看微信、抖音、小红书和邮箱。", size.detailSize, muted))
        }
        val action = smallButton("联系作者", lilac, Mark.MAIL) { parent { showAuthorContacts() } }
        if (size.fitsColumns(212))
            put(row().apply {
                put(detail, 0, WRAP, 1f)
                gap(size.gutter)
                put(action, WRAP)
            })
        else {
            put(detail)
            gap(7)
            put(action, WRAP)
        }
    })
}

private fun HomeActivity.paymentCard(title: String, artwork: Int, size: Int, fill: Int) =
    panel(fill, 23, guardianSizing.inset).apply {
        gravity = Gravity.CENTER_HORIZONTAL
        put(parentText(title, ParentText.ROW).centerText().heading())
        gap(7)
        put(
            codeImage(title, artwork).apply {
                setOnClickListener { parent { showFullCode(title, artwork) } }
            },
            size,
            size,
        )
    }

private fun HomeActivity.codeImage(title: String, artwork: Int, enlarge: Boolean = false) =
    ImageView(this).apply {
        scaleType = ImageView.ScaleType.FIT_CENTER
        contentDescription = title
        AuthorImages.bind(this, artwork, if (enlarge) 1 else 2)
    }

private object AuthorImages {
    private data class Key(val id: Int, val sample: Int)

    private val worker = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())
    private val bitmaps =
        object : LruCache<Key, Bitmap>(16 * 1024 * 1024) {
            override fun sizeOf(key: Key, value: Bitmap) = value.allocationByteCount
        }

    fun bind(view: ImageView, id: Int, sample: Int) {
        val key = Key(id, sample)
        bitmaps.get(key)?.let {
            view.setImageBitmap(it)
            return
        }
        val resources: Resources = view.context.applicationContext.resources
        val target = java.lang.ref.WeakReference(view)
        worker.execute {
            val bitmap =
                bitmaps.get(key)
                    ?: BitmapFactory.decodeResource(
                            resources,
                            id,
                            BitmapFactory.Options().apply {
                                inSampleSize = sample
                                inScaled = false
                            },
                        )
                        ?.also { bitmaps.put(key, it) }
            ui.post { if (bitmap != null) target.get()?.setImageBitmap(bitmap) }
        }
    }
}

private fun HomeActivity.showFullCode(title: String, artwork: Int) {
    dialog?.dismiss()
    val size = minOf(400, contentDp - 34, (viewportDp - 130).coerceAtLeast(124))
    val card =
        col().apply {
            gravity = Gravity.CENTER_HORIZONTAL
            put(codeImage(title, artwork, enlarge = true), size, size)
        }
    glassDialog(title, card, listOf(GlassAction("关闭")), size + 58)
}

private fun HomeActivity.showAuthorContacts() {
    dialog?.dismiss()
    val width = minOf(resources.configuration.screenWidthDp - 32, 650)
    val vertical = width < 440
    val channels =
        listOf(
            "微信" to R.drawable.author_contact_wechat,
            "抖音" to R.drawable.author_contact_douyin,
            "小红书" to R.drawable.author_contact_xiaohongshu,
        )
    val content =
        col().apply {
            pad(14, 8)
            val codes = if (vertical) col() else row().apply { gravity = Gravity.TOP }
            channels.forEachIndexed { index, (title, artwork) ->
                if (index != 0) codes.gap(8)
                val card =
                    panel(white, 17, 7).apply {
                        gravity = Gravity.CENTER_HORIZONTAL
                        put(label(title, 15, ink, true).centerText())
                        gap(5)
                        val size = if (vertical) 142 else minOf(172, (width - 116) / 3)
                        put(codeImage(title + "联系码", artwork), size, size)
                    }
                if (vertical) codes.put(card) else codes.put(card, 0, WRAP, 1f)
            }
            put(codes)
            gap(10)
            put(settingsGroup(settingRow("邮箱", AUTHOR_EMAIL) { chooseAuthorEmail() }))
        }
    glassDialog("联系作者", content, listOf(GlassAction("关闭")), width)
}

private fun HomeActivity.chooseAuthorEmail() {
    choose("作者邮箱", arrayOf("复制邮箱", "用邮件应用打开")) { index ->
        parent {
            if (index == 0) {
                getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("作者邮箱", AUTHOR_EMAIL))
                tell("邮箱已复制。")
            } else {
                try {
                    startActivity(
                        Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", AUTHOR_EMAIL, null))
                    )
                } catch (_: android.content.ActivityNotFoundException) {
                    tell("这台平板还没有设置邮件应用。可以复制邮箱。")
                }
            }
        }
    }
}
