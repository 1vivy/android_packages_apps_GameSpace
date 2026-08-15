/*
 * SPDX-FileCopyrightText: 2026 crDroid Android Project
 * SPDX-License-Identifier: Apache-2.0
 */

package io.chaldeaprjkt.gamespace.performance

import android.content.Context
import android.os.Binder
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import lineageos.performance.IPerformanceStateListener
import lineageos.performance.PerformanceCapability
import lineageos.performance.PerformanceManager
import lineageos.performance.PerformanceRequest
import lineageos.performance.PerformanceRequestResult
import lineageos.performance.PerformanceState
import java.util.UUID

class LineagePerformanceOwner(
    context: Context,
) : PerformancePolicyClient.Owner {
    private val manager = PerformanceManager.getInstance(context)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val token = Binder()
    private var listener: IPerformanceStateListener? = null

    override fun getGeneration(): Long = manager.generation

    override fun getCapability(capability: Int): PerformanceCapability = manager.getCapability(capability)

    override fun getState(capability: Int): PerformanceState = manager.getState(capability)

    override fun subscribe(listener: PerformancePolicyClient.StateListener): Boolean {
        val binderListener =
            object : IPerformanceStateListener.Stub() {
                override fun onStateChanged(state: PerformanceState) {
                    mainHandler.post { listener.onStateChanged(state) }
                }
            }
        if (!manager.subscribe(token, binderListener)) return false
        this.listener = binderListener
        return true
    }

    override fun unsubscribe(): Boolean {
        val result = manager.unsubscribe(token)
        listener = null
        return result
    }

    override fun acquire(request: PerformanceRequest): PerformanceRequestResult = manager.acquire(token, request)

    override fun update(request: PerformanceRequest): PerformanceRequestResult = manager.update(token, request)

    override fun release(
        generation: Long,
        correlationId: String,
    ): PerformanceRequestResult = manager.release(token, PerformanceCapability.GAME_PROFILE, generation, correlationId)

    companion object {
        fun createClient(context: Context): PerformancePolicyClient =
            PerformancePolicyClient(
                LineagePerformanceOwner(context),
                UserHandle.myUserId(),
                context.packageName,
            ) { targetPackage -> "gamespace:$targetPackage:${UUID.randomUUID()}" }
    }
}
