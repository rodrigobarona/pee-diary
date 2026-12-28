package care.eleva.peediary.design

import androidx.compose.ui.graphics.Color
import care.eleva.peediary.R
import care.eleva.peediary.core.model.DrinkType
import care.eleva.peediary.core.model.EntryType
import care.eleva.peediary.core.model.LeakActivity
import care.eleva.peediary.core.model.LeakSeverity
import care.eleva.peediary.core.model.VolumeSize
import care.eleva.peediary.core.rules.TimePeriod

// The icons, colours and texts of the diary's values. The icons are those of
// version 1: Material Design Icons (pictogrammers.com, Apache 2.0).

val EntryType.icon: Int
    get() = when (this) {
        EntryType.Urination -> R.drawable.ic_toilet
        EntryType.Fluid -> R.drawable.ic_cup_water
        EntryType.Leak -> R.drawable.ic_water_alert
    }
val EntryType.accent: Accent
    get() = when (this) {
        EntryType.Urination -> Accent.teal
        EntryType.Fluid -> Accent.coral
        EntryType.Leak -> Accent.red
    }
/** The colour of chart bars and of the dots in the calendar. */
val EntryType.fill: Color get() = if (this == EntryType.Fluid) Palette.coral else accent.color
val EntryType.addTitleKey: String
    get() = when (this) {
        EntryType.Urination -> "entry.addUrination"
        EntryType.Fluid -> "entry.addFluid"
        EntryType.Leak -> "entry.addLeak"
    }
val EntryType.editTitleKey: String
    get() = when (this) {
        EntryType.Urination -> "detail.editUrination"
        EntryType.Fluid -> "detail.editFluid"
        EntryType.Leak -> "detail.editLeak"
    }

val VolumeSize.textKey: String
    get() = when (this) {
        VolumeSize.Small -> "urination.volumeSmall"
        VolumeSize.Medium -> "urination.volumeMedium"
        VolumeSize.Large -> "urination.volumeLarge"
    }

val DrinkType.icon: Int
    get() = when (this) {
        DrinkType.Water -> R.drawable.ic_water
        DrinkType.Coffee -> R.drawable.ic_coffee
        DrinkType.Tea -> R.drawable.ic_tea
        DrinkType.Juice -> R.drawable.ic_fruit_citrus
        DrinkType.Alcohol -> R.drawable.ic_glass_wine
        DrinkType.Other -> R.drawable.ic_cup
    }
val DrinkType.accent: Accent
    get() = when (this) {
        DrinkType.Water -> Accent.sky
        DrinkType.Coffee -> Accent.amber
        DrinkType.Tea -> Accent.green
        DrinkType.Juice -> Accent.orange
        DrinkType.Alcohol -> Accent.violet
        DrinkType.Other -> Accent.gray
    }

val LeakSeverity.icon: Int
    get() = when (this) {
        LeakSeverity.Drops -> R.drawable.ic_water_outline
        LeakSeverity.Moderate -> R.drawable.ic_water
        LeakSeverity.Full -> R.drawable.ic_water_alert
    }

val LeakActivity.icon: Int
    get() = when (this) {
        LeakActivity.Coughing -> R.drawable.ic_lungs
        LeakActivity.Sneezing -> R.drawable.ic_emoticon_sick_outline
        LeakActivity.Laughing -> R.drawable.ic_emoticon_happy_outline
        LeakActivity.Exercise -> R.drawable.ic_run
        LeakActivity.Lifting -> R.drawable.ic_weight_lifter
        LeakActivity.Standing -> R.drawable.ic_human_handsup
        LeakActivity.Walking -> R.drawable.ic_walk
        LeakActivity.Sleeping -> R.drawable.ic_sleep
        LeakActivity.Other -> R.drawable.ic_dots_horizontal
    }

val TimePeriod.icon: Int
    get() = when (this) {
        TimePeriod.EarlyMorning, TimePeriod.Night -> R.drawable.ic_weather_night
        TimePeriod.Morning -> R.drawable.ic_weather_sunny
        TimePeriod.Afternoon -> R.drawable.ic_white_balance_sunny
        TimePeriod.Evening -> R.drawable.ic_weather_sunset
    }
val TimePeriod.color: Color
    get() = when (this) {
        TimePeriod.EarlyMorning, TimePeriod.Night -> Accent.indigo.color
        TimePeriod.Morning -> Accent.amber.color
        TimePeriod.Afternoon -> Accent.orange.color
        TimePeriod.Evening -> Accent.violet.color
    }
