package dev.watchlink.app

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class HealthRationaleActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val padding = (24 * resources.displayMetrics.density).toInt()
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(padding, padding, padding, padding)
        }
        content.addView(TextView(this).apply {
            text = "WatchLink 건강 데이터 사용 안내\n\n워치의 HealthKit에서 사용자가 허용한 걸음 수, 심박, 이동 거리, 활동 칼로리 기록을 최근 24시간 범위에서 읽어 이 Galaxy의 Health Connect에 저장합니다. Galaxy의 건강 화면은 사용자가 읽기 권한을 허용한 경우 오늘 걸음·거리·활동 칼로리 집계와 가장 최근 심박 기록도 표시합니다.\n\n건강 데이터는 WatchLink 서버로 전송하지 않습니다. 권한은 Health Connect에서 언제든 취소할 수 있으며, WatchLink가 쓴 기록은 Health Connect에서 관리할 수 있습니다."
            textSize = 17f
            setTextIsSelectable(true)
        }, LinearLayout.LayoutParams(-1, 0, 1f))
        content.addView(Button(this).apply {
            text = "닫기"
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(-1, -2))
        setContentView(content)
    }
}
