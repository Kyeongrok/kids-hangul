package com.kyeongrok.kidshangul

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * 만들거리 추천을 휴대폰의 Claude 앱에 부탁한다. 그 앱에 로그인된 계정을 쓰므로 컴퓨터도 API 키도 필요 없다.
 * 답은 Claude 앱에 나오고 이 앱으로 돌아오지 않는다.
 */
object LegoClaudeApp {
    private const val PACKAGE = "com.anthropic.claude"

    /** 부탁하는 글을 채워 Claude 앱을 연다. 앱이 없으면(또는 글을 받지 못하면) 거짓. */
    fun open(context: Context, list: LegoList, wish: String): Boolean = start(
        context,
        Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .setPackage(PACKAGE)
            .putExtra(Intent.EXTRA_TEXT, prompt(list, wish)),
    )

    /** 플레이 스토어의 Claude 앱 페이지를 연다. */
    fun openStore(context: Context): Boolean =
        start(context, Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$PACKAGE")))

    private fun start(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        false
    }

    fun prompt(list: LegoList, wish: String): String = buildString {
        appendLine("아이가 가진 레고 부품으로 만들 수 있는 것을 5가지 추천해 줘.")
        if (wish.isNotBlank()) appendLine("만들고 싶은 것: ${wish.trim()}")
        appendLine("- 아래 부품만, 적힌 개수 안에서 써 줘. 모자라면 무엇이 몇 개 모자란지 알려 줘.")
        appendLine("- 하나마다 이름, 어려운 정도(쉬움·보통·어려움), 주로 쓰는 부품, 만드는 방법을 짧게 적어 줘.")
        appendLine("- 아이가 읽을 수 있게 쉬운 한국어로 써 줘.")
        appendLine()
        appendLine("내 부품 ${list.total}개 (부품 번호 · 이름 · 색 · 개수)")
        list.items.forEach { appendLine("${it.id} · ${it.name} · ${it.color ?: "색 모름"} · ${it.count}개") }
    }.trimEnd()
}
