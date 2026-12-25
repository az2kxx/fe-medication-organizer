package com.elcomp.medicationorganizer.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.elcomp.medicationorganizer.features.plan.data.PlanRepository
import com.elcomp.medicationorganizer.core.demo.DoseOccurrence
import com.elcomp.medicationorganizer.core.demo.DoseStatus
import com.elcomp.medicationorganizer.core.time.rememberLocalDate
import com.elcomp.medicationorganizer.core.ui.AppActionButton
import com.elcomp.medicationorganizer.core.ui.LoadContent
import com.elcomp.medicationorganizer.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun TodayDoseSummary(plans: PlanRepository, organizerId: Long, revision: Long, onReport: (DoseOccurrence) -> Unit) {
    val today = rememberLocalDate()
    key(plans, organizerId, today, revision) {
        LoadContent(load = {
            plans.dailyPlan(today, organizerId)
                .filter { it.status == DoseStatus.PENDING }
                .minWithOrNull(compareBy(DoseOccurrence::scheduledTime, DoseOccurrence::id))
        }) { dose ->
            Surface(
                modifier = Modifier.fillMaxWidth().testTag("simplified-dose"),
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = MaterialTheme.shapes.large,
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        stringResource(
                            if (dose == null) Res.string.simplified_no_dose else Res.string.simplified_next_dose,
                        ),
                        modifier = Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleLarge,
                    )
                    if (dose != null) {
                        Text(dose.scheduledTime, style = MaterialTheme.typography.headlineLarge)
                        Text(dose.medicationName, style = MaterialTheme.typography.bodyLarge)
                        AppActionButton(
                            text = stringResource(Res.string.intake_report, dose.medicationName),
                            onClick = { onReport(dose) },
                            modifier = Modifier.fillMaxWidth().testTag("today-report-dose"),
                        )
                    }
                }
            }
        }
    }
}
