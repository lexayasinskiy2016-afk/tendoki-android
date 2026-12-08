package com.narlow.tendoki

import android.service.notification.NotificationListenerService

/**
 * Пустая служба. Она нужна только для того, чтобы Android разрешил TENDOKI
 * видеть плеер Spotify и управлять им (как это делают умные часы).
 * Уведомления TENDOKI не читает и никуда не отправляет.
 */
class TendokiListener : NotificationListenerService()
