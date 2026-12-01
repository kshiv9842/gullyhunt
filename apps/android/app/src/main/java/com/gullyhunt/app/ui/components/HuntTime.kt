package com.gullyhunt.app.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.HourglassBottom
import androidx.compose.material.icons.filled.TimerOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.gullyhunt.app.R
import com.gullyhunt.app.core.HuntTtl
import com.gullyhunt.app.data.model.Hunt
import kotlinx.coroutines.delay

/** Now, ticking once a minute, so "time left" stays right while a screen is open. */
@Composable
fun rememberMinuteClock(): Long {
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(60_000L - System.currentTimeMillis() % 60_000L)
            value = System.currentTimeMillis()
        }
    }
    return now
}

/** "5 h 20 min" / "6 d 3 h" / "45 min". */
@Composable
fun durationText(minutes: Long): String {
    val d = minutes / (24 * 60)
    val h = (minutes / 60) % 24
    val m = minutes % 60
    return when {
        // Up to two days in hours ("24 h"), longer in days ("7 days", "6 d 5 h").
        minutes > 48 * 60 && h == 0L -> stringResource(R.string.dur_days, d)
        minutes > 48 * 60 -> stringResource(R.string.dur_days_hours, d, h)
        minutes >= 60 && m == 0L -> stringResource(R.string.dur_hours, minutes / 60)
        minutes >= 60 -> stringResource(R.string.dur_hours_minutes, minutes / 60, m)
        else -> stringResource(R.string.dur_minutes, m.coerceAtLeast(1))
    }
}

/**
 * Time-bound games (owner, 30 Nov 2026): how long this hunt (and its code) still works, or that
 * it has ended, with why. Shown on the hunt screen.
 */
@Composable
fun HuntTimeCard(hunt: Hunt, modifier: Modifier = Modifier) {
    val now = rememberMinuteClock()
    val left = HuntTtl.minutesLeft(hunt.expiresAtMillis, now) ?: return
    val over = hunt.isExpired(now)
    val bg = if (over) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
    Surface(shape = MaterialTheme.shapes.medium, color = bg, modifier = modifier.fillMaxWidth().testTag(if (over) "hunt_time_over" else "hunt_time_left")) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (over) Icons.Filled.TimerOff else Icons.Filled.HourglassBottom, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                if (over) stringResource(R.string.hunt_time_over)
                else stringResource(R.string.hunt_time_left, durationText(left)),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

/** Short label for lists: "Ends in 5 h 20 min" / "Ended". Null when the hunt has no end time. */
@Composable
fun huntTimeLabel(hunt: Hunt, now: Long): String? {
    val left = HuntTtl.minutesLeft(hunt.expiresAtMillis, now) ?: return null
    return if (hunt.isExpired(now)) stringResource(R.string.hunt_time_ended_short)
    else stringResource(R.string.hunt_time_left_short, durationText(left))
}
