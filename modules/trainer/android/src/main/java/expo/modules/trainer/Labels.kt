package expo.modules.trainer

import android.content.Context
import java.text.DecimalFormat

internal val Mode.label: Int
  get() = when (this) {
    Mode.STANDARD -> R.string.trainer_mode_standard
    Mode.ECCENTRIC -> R.string.trainer_mode_eccentric
    Mode.CHAIN -> R.string.trainer_mode_chain
    Mode.SPEED -> R.string.trainer_mode_speed
  }

internal val Mode.icon: Int
  get() = when (this) {
    Mode.STANDARD -> R.drawable.trainer_standard
    Mode.ECCENTRIC -> R.drawable.trainer_eccentric
    Mode.CHAIN -> R.drawable.trainer_chain
    Mode.SPEED -> R.drawable.trainer_speed
  }

internal val TrainerState.unitLabel: Int
  get() = if (pounds) R.string.trainer_unit_lb else R.string.trainer_unit_kg

internal val TrainerState.statusLabel: Int
  get() = when (connection) {
    Connection.SEARCHING -> R.string.trainer_searching
    Connection.CONNECTING -> R.string.trainer_connecting
    Connection.CONNECTED -> R.string.trainer_connected
    Connection.IDLE -> when (problem) {
      Problem.PERMISSION -> R.string.trainer_problem_permission
      Problem.BLUETOOTH_OFF -> R.string.trainer_problem_bluetooth_off
      Problem.NOT_FOUND -> R.string.trainer_problem_not_found
      Problem.LOST -> R.string.trainer_problem_lost
      Problem.UNSUPPORTED -> R.string.trainer_problem_unsupported
      null -> R.string.trainer_idle
    }
  }

/** The connection in a word or two, under the Quick Settings tile's title. */
internal val TrainerState.tileStatusLabel: Int
  get() = when (connection) {
    Connection.SEARCHING -> R.string.trainer_searching
    Connection.CONNECTING -> R.string.trainer_connecting
    Connection.CONNECTED -> R.string.trainer_connected
    Connection.IDLE -> R.string.trainer_idle
  }

/** What the trainer's error code asks of the user, or null when there is no error. */
internal val TrainerState.faultLabel: Int?
  get() = when (fault) {
    0 -> null
    4 -> R.string.trainer_fault_heat
    5, 6 -> R.string.trainer_fault_rope
    else -> R.string.trainer_fault_restart
  }

/** The weight as chosen to be seen: one cable's, or both cables' together. */
internal fun TrainerState.shownWeight(view: WeightView = weightView) = weight * view.cables

/** The unit with what it covers, such as "kg per cable" or "kg total". */
internal fun TrainerState.viewUnit(context: Context, view: WeightView = weightView): String = context.getString(
  if (view == WeightView.CABLE) R.string.trainer_each else R.string.trainer_total,
  context.getString(unitLabel)
)

/** The weight with its unit, such as "8 kg per cable" or "16 kg total". */
internal fun TrainerState.weightText(context: Context, view: WeightView = weightView) =
  "${formatWeight(shownWeight(view))} ${viewUnit(context, view)}"

/** A weight with at most one decimal, in the device's locale: 12, 12.5 or 12,5. */
internal fun formatWeight(weight: Double): String = DecimalFormat("0.#").format(weight)
