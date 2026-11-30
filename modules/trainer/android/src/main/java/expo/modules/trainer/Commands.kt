package expo.modules.trainer

/**
 * The commands waiting for the next send slot, kept in an order that never leaves the trainer
 * pulling when it should not: a release goes out before anything else and cancels every engage
 * still waiting, and a mode change happens only between a release and an engage.
 */
class CommandQueue {
  enum class Kind { RELEASE, ENGAGE, LOAD }

  class Command(val kind: Kind, val frame: ByteArray)

  private val commands = ArrayDeque<Command>()

  val isEmpty: Boolean
    get() = commands.isEmpty()

  /** The kinds waiting, in the order they go out. */
  val kinds: List<Kind>
    get() = commands.map { it.kind }

  fun clear() = commands.clear()

  fun next(): Command? = commands.removeFirstOrNull()

  /** A command the link refused goes out again before anything else. */
  fun retry(command: Command) = commands.addFirst(command)

  /** Stopping comes first: it jumps the queue and drops any engage still waiting behind it. */
  fun release() {
    commands.removeAll { it.kind != Kind.LOAD }
    commands.addFirst(Command(Kind.RELEASE, Protocol.resistance(false)))
  }

  fun engage() {
    commands.addLast(Command(Kind.ENGAGE, Protocol.resistance(true)))
  }

  /** A new load replaces one still waiting at the end instead of piling up behind it. */
  fun load(frame: ByteArray) {
    if (commands.lastOrNull()?.kind == Kind.LOAD) commands.removeLast()
    commands.addLast(Command(Kind.LOAD, frame))
  }

  /**
   * The trainer only changes mode while released. With [release], the new mode goes out between
   * a release and, with [reengage], an engage.
   */
  fun changeMode(frame: ByteArray, release: Boolean, reengage: Boolean) {
    if (!release) return load(frame)
    commands.addLast(Command(Kind.RELEASE, Protocol.resistance(false)))
    commands.addLast(Command(Kind.LOAD, frame))
    if (reengage) engage()
  }
}
