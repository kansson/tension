import Add from '@expo/material-symbols/add.xml'
import ArrowBack from '@expo/material-symbols/arrow_back.xml'
import Autoplay from '@expo/material-symbols/autoplay.xml'
import Bluetooth from '@expo/material-symbols/bluetooth.xml'
import BluetoothDisabled from '@expo/material-symbols/bluetooth_disabled.xml'
import BookmarkAdd from '@expo/material-symbols/bookmark_add.xml'
import Close from '@expo/material-symbols/close.xml'
import Contrast from '@expo/material-symbols/contrast.xml'
import ConversionPath from '@expo/material-symbols/conversion_path.xml'
import Delete from '@expo/material-symbols/delete.xml'
import ErrorIcon from '@expo/material-symbols/error.xml'
import Exercise from '@expo/material-symbols/exercise.xml'
import FitnessCenter from '@expo/material-symbols/fitness_center.xml'
import History from '@expo/material-symbols/history.xml'
import Info from '@expo/material-symbols/info.xml'
import Language from '@expo/material-symbols/language.xml'
import License from '@expo/material-symbols/license.xml'
import Link from '@expo/material-symbols/link.xml'
import Notifications from '@expo/material-symbols/notifications.xml'
import PictureInPicture from '@expo/material-symbols/picture_in_picture.xml'
import Remove from '@expo/material-symbols/remove.xml'
import RestartAlt from '@expo/material-symbols/restart_alt.xml'
import Science from '@expo/material-symbols/science.xml'
import Settings from '@expo/material-symbols/settings.xml'
import South from '@expo/material-symbols/south.xml'
import Speed from '@expo/material-symbols/speed.xml'
import SwapVert from '@expo/material-symbols/swap_vert.xml'
import Update from '@expo/material-symbols/update.xml'
import VolumeUp from '@expo/material-symbols/volume_up.xml'

/** Every icon the app draws, named for what it means rather than how it looks. */
export const glyphs = {
  back: ArrowBack,
  bluetooth: Bluetooth,
  bluetoothOff: BluetoothDisabled,
  close: Close,
  decrease: Remove,
  floatingControls: PictureInPicture,
  forget: Delete,
  history: History,
  increase: Add,
  info: Info,
  language: Language,
  licenses: License,
  modeChain: Link,
  modeEccentric: South,
  modeSpeed: Speed,
  modeStandard: FitnessCenter,
  newSet: RestartAlt,
  notifications: Notifications,
  openOnConnect: Autoplay,
  repSound: VolumeUp,
  saveTrainer: BookmarkAdd,
  settings: Settings,
  simulated: Science,
  switchView: SwapVert,
  theme: Contrast,
  trainer: Exercise,
  update: Update,
  updateChannel: ConversionPath,
  warning: ErrorIcon,
} satisfies Record<string, number>

export type Glyph = keyof typeof glyphs
