package com.ninemroom.app

import android.app.ActivityManager
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.Process
import androidx.core.content.ContextCompat
import com.ninemroom.app.data.AppCategoryStore
import com.ninemroom.app.data.AppRuleStore
import com.ninemroom.app.data.DisciplineStore
import com.ninemroom.app.data.FocusTimerController
import com.ninemroom.app.data.LocalUsageHistoryStore
import com.ninemroom.app.data.StatusLayoutStore
import com.ninemroom.app.data.TodoStore

class NineRoomApplication : Application() {
    lateinit var roomController: RoomController
        private set
    lateinit var todoStore: TodoStore
        private set
    lateinit var appRuleStore: AppRuleStore
        private set
    lateinit var appCategoryStore: AppCategoryStore
        private set
    lateinit var statusLayoutStore: StatusLayoutStore
        private set
    lateinit var focusTimer: FocusTimerController
        private set
    lateinit var disciplineStore: DisciplineStore
        private set
    lateinit var localUsageHistory: LocalUsageHistoryStore
        private set

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> roomController.onScreenOff()
                Intent.ACTION_SCREEN_ON -> roomController.onScreenOn()
                Intent.ACTION_USER_PRESENT -> roomController.onUserPresent()
            }
        }
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            roomController.onNetworkAvailable()
        }
    }

    private fun isMainProcess(): Boolean {
        val processName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            getProcessName()
        } else {
            val pid = Process.myPid()
            runCatching {
                getSystemService(ActivityManager::class.java)
                    ?.runningAppProcesses
                    ?.firstOrNull { it.pid == pid }
                    ?.processName
            }.getOrNull()
        }
        return processName.isNullOrBlank() || processName == packageName
    }

    override fun onCreate() {
        super.onCreate()
        // MediaListenerService 运行在极轻独立进程 :media 中，避免系统通知唤醒主进程及后台协程
        if (!isMainProcess()) return

        todoStore = TodoStore(this)
        appRuleStore = AppRuleStore(this)
        appCategoryStore = AppCategoryStore(this)
        statusLayoutStore = StatusLayoutStore(this)
        focusTimer = FocusTimerController(this)
        disciplineStore = DisciplineStore(this)
        localUsageHistory = LocalUsageHistoryStore(this)
        roomController = RoomController(
            this,
            todoStore,
            appRuleStore,
            appCategoryStore,
            statusLayoutStore,
            focusTimer,
            disciplineStore,
            localUsageHistory,
        )
        ContextCompat.registerReceiver(
            this,
            screenReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        runCatching {
            getSystemService(ConnectivityManager::class.java)
                .registerDefaultNetworkCallback(networkCallback)
        }
    }
}
