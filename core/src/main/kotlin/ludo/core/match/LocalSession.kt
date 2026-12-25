package ludo.core.match

import ludo.core.net.toState
import ludo.core.rules.Event
import ludo.core.rules.GameState
import ludo.core.rules.Outcome
import ludo.core.rules.Phase
import ludo.core.rules.Rules
import ludo.core.rules.SEATS

/** Everyone round one phone. There is nobody to cheat, so one die is thrown in the open. */
class LocalSession(
    start: GameState,
    private val names: List<String>,
    private val keeper: Keeper,
    private val die: () -> Int,
) : TableSession() {

    constructor(saved: SavedTable, names: List<String>, keeper: Keeper, die: () -> Int) :
        this(requireNotNull(saved.state?.toState()), names, keeper, die)

    init {
        state = start
        keeper.save(SavedTable.of(start))
    }

    override val mySeat: Int? get() = null

    override val players: List<Player> =
        (0 until SEATS).filter { start.inGame[it] }.map { Player(it, names[it], here = true) }

    override val again: Set<Int> get() = emptySet()

    override fun canRoll(): Boolean = state?.phase == Phase.ROLL

    override fun roll(): Boolean = canRoll() && take(Rules.rollHere(state!!, die()))

    override fun canMove(): Boolean = state?.phase == Phase.MOVE

    override fun move(token: Int): Boolean {
        val s = state ?: return false
        return take(Rules.apply(s, Event.Move(s.toMove, token)))
    }

    override fun askAgain() {
        take(Rules.apply(state ?: return, Event.NewGame))
    }

    private fun take(outcome: Outcome?): Boolean {
        outcome ?: return false
        state = outcome.state
        keeper.save(SavedTable.of(outcome.state))
        listener?.onEffects(outcome.effects, outcome.state)
        listener?.onChanged()
        return true
    }
}
