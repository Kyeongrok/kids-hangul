package com.kyeongrok.kidshangul

import android.app.Application
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 새 버전 확인과 설치. 따라 쓰기 화면들은 각자 상태를 들고 있어 여기서는 업데이트만 맡는다. */
class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val mutableUpdate = MutableStateFlow<AppRelease?>(null)

    /** 켤 때 찾은 새 버전. 없으면 null이다. */
    val update = mutableUpdate.asStateFlow()

    private val mutableUpdateProgress = MutableStateFlow<Float?>(null)
    val updateProgress = mutableUpdateProgress.asStateFlow()

    private val mutableCheckingUpdate = MutableStateFlow(false)
    val checkingUpdate = mutableCheckingUpdate.asStateFlow()

    init {
        viewModelScope.launch { mutableUpdate.value = AppUpdate.findNewerRelease() }
    }

    /** 설정에서 직접 확인한다. 결과는 화면이 알림으로 보여 준다. */
    fun checkForUpdate(onResult: (UpdateCheck) -> Unit) {
        if (mutableCheckingUpdate.value) return
        mutableCheckingUpdate.value = true
        viewModelScope.launch {
            val result = AppUpdate.check()
            if (result is UpdateCheck.Newer) mutableUpdate.value = result.release
            mutableCheckingUpdate.value = false
            onResult(result)
        }
    }

    fun installUpdate() {
        val release = mutableUpdate.value ?: return
        if (mutableUpdateProgress.value != null) return
        viewModelScope.launch {
            mutableUpdateProgress.value = 0f
            try {
                AppUpdate.install(getApplication(), release) { mutableUpdateProgress.value = it }
            } catch (e: Exception) {
                Toast.makeText(getApplication(), "새 버전을 받지 못했습니다: ${e.message}", Toast.LENGTH_LONG).show()
            } finally {
                mutableUpdateProgress.value = null
            }
        }
    }
}
