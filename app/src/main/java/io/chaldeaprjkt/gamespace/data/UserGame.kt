/*
 * Copyright (C) 2021 Chaldeaprjkt
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.chaldeaprjkt.gamespace.data

import io.chaldeaprjkt.gamespace.performance.PerformancePolicyClient
import io.chaldeaprjkt.gamespace.performance.PerformanceProfilePersistence
import lineageos.performance.PerformanceProfile


data class UserGame(val packageName: String, val mode: Int = PerformanceProfile.STANDARD) {
    init {
        require(PerformancePolicyClient.isKnownProfile(mode)) {
            "Unknown performance profile $mode"
        }
    }

    override fun toString(): String =
        "$packageName=${PerformanceProfilePersistence.encode(mode)}"

    companion object {
        fun fromSettings(data: String): UserGame? {
            val fields = data.split("=", limit = 2)
            if (fields.size != 2 || fields.first().isEmpty()) return null
            return PerformanceProfilePersistence.decode(fields.last())
                ?.let { UserGame(fields.first(), it) }
        }
    }
}
