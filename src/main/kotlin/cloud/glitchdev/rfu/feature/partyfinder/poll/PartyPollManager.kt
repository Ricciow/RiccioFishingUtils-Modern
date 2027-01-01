package cloud.glitchdev.rfu.feature.partyfinder.poll

import cloud.glitchdev.rfu.config.categories.PartySettings
import cloud.glitchdev.rfu.constants.chat.PartyPollMode
import cloud.glitchdev.rfu.constants.chat.RegexConstants.PLAYER_REGEX
import cloud.glitchdev.rfu.constants.text.TextColor
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.chat.registerAllowGameEvent
import cloud.glitchdev.rfu.events.managers.chat.registerGameEvent
import cloud.glitchdev.rfu.events.managers.connection.registerDisconnectEvent
import cloud.glitchdev.rfu.events.managers.party.registerOnPartyChangeEvent
import cloud.glitchdev.rfu.feature.Feature
import cloud.glitchdev.rfu.feature.RFUFeature
import cloud.glitchdev.rfu.utils.Chat
import cloud.glitchdev.rfu.utils.Coroutines
import cloud.glitchdev.rfu.utils.Party
import cloud.glitchdev.rfu.utils.TextUtils
import cloud.glitchdev.rfu.utils.User
import cloud.glitchdev.rfu.utils.dsl.removeRankTag
import cloud.glitchdev.rfu.utils.dsl.toExactRegex
import cloud.glitchdev.rfu.utils.network.PartyWebSocket
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@RFUFeature
object PartyPollManager : Feature {
    private enum class PollBackend { HYPIXEL, RFU }

    private data class QueuedPoll(val applicant: String, val isPartyFinder: Boolean)

    private class ActivePoll(
        val applicant: String,
        val isPartyFinder: Boolean,
        val backend: PollBackend,
        val votes: MutableMap<String, Boolean> = mutableMapOf(),
        var timeoutJob: Job? = null,
        var hypixelCreatedSeen: Boolean = false
    )

    private val USERNAME_REGEX = Regex("^[0-9a-zA-Z_]{3,16}$")
    private val PARTY_CHAT_REGEX = """Party > ($PLAYER_REGEX): (.*)""".toExactRegex()

    private val RFU_START_REGEX =
        Regex("""^\[RFUPF\] Poll: Invite (\w{3,16}) to the party\? Type y/n in party chat \((\d+)s\)$""")
    private val RFU_RESULT_REGEX =
        Regex("""^\[RFUPF\] Poll (passed|rejected) for (\w{3,16}) \(Yes: (\d+), No: (\d+)\)(.*)$""")
    private val RFU_NO_VOTES_REGEX =
        Regex("""^\[RFUPF\] Poll ended for (\w{3,16}) with no votes\.$""")

    private val HYPIXEL_QUESTION_REGEX =
        Regex("""Question:\s*Invite\s+(\w{3,16})\s+to the party\?""", RegexOption.IGNORE_CASE)
    private val HYPIXEL_OPTION_VOTES_REGEX =
        Regex("""(?m)^\s*(Yes|No)\s*-\s*(\d+)\s+Votes?\b""", RegexOption.IGNORE_CASE)

    private val YES_VOTES = setOf("y", "yes", "yea", "yeah", "yep", "+1")
    private val NO_VOTES = setOf("n", "no", "nah", "nope", "-1")

    private val HYPIXEL_INITIAL_TIMEOUT = 38.seconds
    private val HYPIXEL_AFTER_CREATED_TIMEOUT = 34.seconds
    private val RFU_POLL_TIMER_BUFFER = 1200.milliseconds
    private val OBSERVED_POLL_BUFFER = 2.seconds
    private val NEXT_POLL_DELAY = 1500.milliseconds

    private val lock = Any()
    private val queue = ArrayDeque<QueuedPoll>()
    private var activePoll: ActivePoll? = null
    private var nextPollJob: Job? = null
    private var featureScope: EventScope? = null
    @Volatile
    private var observedRfuPollUntil: Instant = Instant.DISTANT_PAST

    override fun onInitialize(scope: EventScope) {
        featureScope = scope
        scope.onClose {
            resetState()
            featureScope = null
        }

        scope.registerDisconnectEvent {
            resetState()
        }

        scope.registerOnPartyChangeEvent { inParty, isLeader, _, members ->
            if (!inParty) {
                resetState()
                return@registerOnPartyChangeEvent
            }
            if (!isLeader) {
                cancelAllSilently()
                return@registerOnPartyChangeEvent
            }
            synchronized(lock) {
                queue.removeAll { (val applicant, val isPartyFinder) ->
                    isPartyFinder && members.keys.any { it.equals(applicant, ignoreCase = true) }
                }
            }
        }

        scope.registerAllowGameEvent(PARTY_CHAT_REGEX, priority = 25) { _, _, _, matches ->
            val groups = matches?.groupValues ?: return@registerAllowGameEvent true
            handlePartyChat(groups[1].removeRankTag(), groups[2].trim())
        }

        scope.registerGameEvent { _, plainText, _, _ ->
            handleHypixelMessage(plainText)
        }
    }

    fun enqueuePoll(applicant: String, isPartyFinder: Boolean) {
        val cleanApplicant = applicant.trim()
        if (!USERNAME_REGEX.matches(cleanApplicant)) {
            if (!isPartyFinder) {
                Chat.sendMessage(TextUtils.rfupfLiteral("Invalid username: $cleanApplicant", TextColor.LIGHT_RED))
            }
            return
        }

        if (!Party.inParty || !Party.isLeader) {
            if (isPartyFinder) {
                Party.promptInvite(cleanApplicant)
            } else {
                Chat.sendMessage(TextUtils.rfupfLiteral("You must be the party leader to start a party poll!", TextColor.LIGHT_RED))
            }
            return
        }

        if (isPartyFinder && Party.memberCount <= 1) {
            Party.promptInvite(cleanApplicant)
            return
        }

        if (isPartyFinder && (isPartyFull() || Party.members.keys.any { it.equals(cleanApplicant, ignoreCase = true) })) {
            return
        }

        var queuedPosition: Int? = null
        var pollToStart: QueuedPoll? = null

        synchronized(lock) {
            if (activePoll?.applicant.equals(cleanApplicant, ignoreCase = true) ||
                queue.any { it.applicant.equals(cleanApplicant, ignoreCase = true) }
            ) {
                if (!isPartyFinder) {
                    Chat.sendMessage(TextUtils.rfupfLiteral("A poll for $cleanApplicant is already active or queued.", TextColor.YELLOW))
                }
                return
            }

            val request = QueuedPoll(cleanApplicant, isPartyFinder)
            if (activePoll == null && nextPollJob == null) {
                pollToStart = request
            } else {
                queue.addLast(request)
                queuedPosition = queue.size
            }
        }

        queuedPosition?.let { pos ->
            Chat.sendMessage(TextUtils.rfupfLiteral("Queued party poll for $cleanApplicant (#$pos in queue).", TextColor.YELLOW))
            return
        }

        pollToStart?.let { startPoll(it) }
    }

    fun clearAllPolls() {
        val hadAny = synchronized(lock) {
            val any = activePoll != null || queue.isNotEmpty()
            activePoll?.timeoutJob?.cancel()
            activePoll = null
            nextPollJob?.cancel()
            nextPollJob = null
            queue.clear()
            any
        }
        observedRfuPollUntil = Instant.DISTANT_PAST

        val msg = if (hadAny) "Cleared active poll and poll queue." else "There are no active or queued party polls."
        Chat.sendMessage(TextUtils.rfupfLiteral(msg, TextColor.YELLOW))
    }

    private fun startPoll(request: QueuedPoll) {
        if (!Party.inParty || !Party.isLeader) {
            if (request.isPartyFinder) Party.promptInvite(request.applicant)
            cancelAllSilently()
            return
        }

        if (request.isPartyFinder && isPartyFull()) {
            clearQueueInternal()
            return
        }

        if (request.isPartyFinder && Party.members.keys.any { it.equals(request.applicant, ignoreCase = true) }) {
            scheduleNextPoll()
            return
        }

        val useHypixel = PartySettings.partyPollMode == PartyPollMode.PREFER_HYPIXEL && User.hasHypixelPollAccess()
        if (useHypixel) {
            val poll = ActivePoll(request.applicant, request.isPartyFinder, PollBackend.HYPIXEL)
            synchronized(lock) { activePoll = poll }
            Chat.sendCommand("p poll Invite ${poll.applicant} to the party?/Yes/No")
            scheduleHypixelTimeout(poll, HYPIXEL_INITIAL_TIMEOUT)
            return
        }

        if (Chat.isMuted) {
            Chat.sendMessage(TextUtils.rfupfLiteral("Cannot start RFU party poll for ${request.applicant} while muted.", TextColor.LIGHT_RED))
            if (request.isPartyFinder) Party.promptInvite(request.applicant)
            scheduleNextPoll()
            return
        }

        val poll = ActivePoll(request.applicant, request.isPartyFinder, PollBackend.RFU)
        synchronized(lock) { activePoll = poll }

        val durationSeconds = PartySettings.rfuPollDuration.coerceIn(10, 60)
        val duration = durationSeconds.seconds
        observedRfuPollUntil = Clock.System.now() + duration + OBSERVED_POLL_BUFFER
        Chat.sendPartyMessage(PartyPollFormatter.formatStartMessage(poll.applicant, durationSeconds))
        scheduleTimeout(poll, duration + RFU_POLL_TIMER_BUFFER) {
            val counts = synchronized(lock) {
                if (activePoll !== poll) return@synchronized null
                activePoll = null
                poll.votes.values.count { it } to poll.votes.values.count { !it }
            } ?: return@scheduleTimeout

            finishPoll(poll, counts.first, counts.second, announceInPartyChat = true)
        }
    }

    private fun handlePartyChat(sender: String, message: String): Boolean {
        if (message.startsWith("[RFUPF] Poll") && tryFormatRfuMessage(sender, message)) {
            return false
        }

        val vote = when (message.lowercase()) {
            in YES_VOTES -> true
            in NO_VOTES -> false
            else -> return true
        }

        val isOwnRfuPoll: Boolean
        val finished: Pair<ActivePoll, Pair<Int, Int>>?

        synchronized(lock) {
            val poll = activePoll
            isOwnRfuPoll = poll != null && poll.backend == PollBackend.RFU
            finished = if (isOwnRfuPoll) recordRfuVoteLocked(poll, sender, vote) else null
        }

        if (!isOwnRfuPoll && Clock.System.now() >= observedRfuPollUntil) return true

        if (sender.equals(User.getUsername(), ignoreCase = true)) {
            val label = if (vote) "${TextColor.LIGHT_GREEN}Yes" else "${TextColor.LIGHT_RED}No"
            Chat.sendMessage(TextUtils.rfupfLiteral("Vote registered: $label", TextColor.YELLOW))
        }

        finished?.let { [poll, counts] ->
            finishPoll(poll, counts.first, counts.second, announceInPartyChat = true)
        }

        return false
    }

    private fun tryFormatRfuMessage(sender: String, message: String): Boolean {
        RFU_START_REGEX.matchEntire(message)?.let { match ->
            val durationText = match.groupValues[2]
            val duration = (durationText.toIntOrNull()?.coerceIn(10, 60) ?: 30).seconds
            observedRfuPollUntil = Clock.System.now() + duration + OBSERVED_POLL_BUFFER
            Chat.sendMessage(PartyPollFormatter.buildPollCard(sender, match.groupValues[1], durationText))
            return true
        }

        RFU_RESULT_REGEX.matchEntire(message)?.let { match ->
            val outcome = when {
                match.groupValues[1] == "rejected" -> PollOutcome.REJECTED
                match.groupValues[5].contains("already full", ignoreCase = true) -> PollOutcome.PASSED_FULL
                else -> PollOutcome.PASSED
            }
            observedRfuPollUntil = Instant.DISTANT_PAST
            Chat.sendMessage(
                PartyPollFormatter.buildResultCard(
                    applicant = match.groupValues[2],
                    yesVotes = match.groupValues[3].toIntOrNull() ?: 0,
                    noVotes = match.groupValues[4].toIntOrNull() ?: 0,
                    outcome = outcome
                )
            )
            return true
        }

        RFU_NO_VOTES_REGEX.matchEntire(message)?.let { match ->
            observedRfuPollUntil = Instant.DISTANT_PAST
            Chat.sendMessage(PartyPollFormatter.buildResultCard(match.groupValues[1], 0, 0, PollOutcome.NO_VOTES))
            return true
        }

        return false
    }

    private fun recordRfuVoteLocked(poll: ActivePoll, voter: String, vote: Boolean): Pair<ActivePoll, Pair<Int, Int>>? {
        poll.votes[voter.lowercase()] = vote
        val yesCount = poll.votes.values.count { it }
        val noCount = poll.votes.values.count { !it }
        val remaining = maxOf(Party.memberCount, poll.votes.size, 1) - poll.votes.size
        val passOnTie = PartySettings.partyPollPassOnTie

        val yesGuaranteed = if (passOnTie) yesCount > 0 && yesCount >= noCount + remaining else yesCount > noCount + remaining
        val noGuaranteed = if (passOnTie) noCount > yesCount + remaining else noCount >= yesCount + remaining

        if (remaining <= 0 || yesGuaranteed || noGuaranteed) {
            poll.timeoutJob?.cancel()
            poll.timeoutJob = null
            activePoll = null
            return poll to (yesCount to noCount)
        }
        return null
    }

    private fun handleHypixelMessage(plainText: String) {
        val current = synchronized(lock) { activePoll } ?: return
        if (current.backend != PollBackend.HYPIXEL) return

        if (!current.hypixelCreatedSeen) {
            if (plainText.contains("poll", ignoreCase = true) &&
                (plainText.contains("already", ignoreCase = true) ||
                    plainText.contains("wait until the current poll ends", ignoreCase = true))
            ) {
                if (clearIfActive(current)) {
                    Chat.sendMessage(
                        TextUtils.rfupfLiteral(
                            "Another Hypixel poll is already active! Use /rfupoll ${current.applicant} once it ends or invite manually.",
                            TextColor.YELLOW
                        )
                    )
                    if (current.isPartyFinder) Party.promptInvite(current.applicant)
                    scheduleNextPoll()
                }
                return
            }

            if (plainText.contains("Party Leader", ignoreCase = true) ||
                plainText.contains("not in a party", ignoreCase = true)
            ) {
                if (clearIfActive(current)) {
                    if (current.isPartyFinder) Party.promptInvite(current.applicant)
                    clearQueueInternal()
                }
                return
            }
        }

        val applicant = HYPIXEL_QUESTION_REGEX.find(plainText)?.groupValues?.getOrNull(1)
        if (applicant != null && applicant.equals(current.applicant, ignoreCase = true)) {
            if (plainText.contains("created a poll!", ignoreCase = true)) {
                val shouldUpdate = synchronized(lock) {
                    if (activePoll !== current || current.hypixelCreatedSeen) return@synchronized false
                    current.hypixelCreatedSeen = true
                    true
                }
                if (shouldUpdate) scheduleHypixelTimeout(current, HYPIXEL_AFTER_CREATED_TIMEOUT)
                return
            }

            val voteMatches = HYPIXEL_OPTION_VOTES_REGEX.findAll(plainText).toList()
            if (voteMatches.isNotEmpty()) {
                if (clearIfActive(current)) {
                    var yesVotes = 0
                    var noVotes = 0
                    voteMatches.forEach { match ->
                        val count = match.groupValues[2].toIntOrNull() ?: 0
                        if (match.groupValues[1].equals("Yes", ignoreCase = true)) yesVotes = count else noVotes = count
                    }
                    finishPoll(current, yesVotes, noVotes, announceInPartyChat = false)
                }
                return
            }
        }

        if (current.hypixelCreatedSeen &&
            (plainText.contains("no one voted", ignoreCase = true) ||
                plainText.contains("ended with no votes", ignoreCase = true)) &&
            clearIfActive(current)
        ) {
            finishPoll(current, 0, 0, announceInPartyChat = false)
        }
    }

    private fun finishPoll(poll: ActivePoll, yesVotes: Int, noVotes: Int, announceInPartyChat: Boolean) {
        if (announceInPartyChat) observedRfuPollUntil = Instant.DISTANT_PAST

        val outcome = when {
            yesVotes + noVotes == 0 -> PollOutcome.NO_VOTES
            !didPollPass(yesVotes, noVotes) -> PollOutcome.REJECTED
            poll.isPartyFinder && isPartyFull() -> PollOutcome.PASSED_FULL
            else -> PollOutcome.PASSED
        }

        if (outcome == PollOutcome.PASSED) {
            if (poll.isPartyFinder) {
                Party.sendPFInvite(poll.applicant, preventDuplicate = true)
            } else {
                Chat.sendCommand("party ${poll.applicant}")
            }
        }

        if (announceInPartyChat && !Chat.isMuted) {
            Chat.sendPartyMessage(PartyPollFormatter.formatResultMessage(poll.applicant, yesVotes, noVotes, outcome))
        } else {
            Chat.sendMessage(PartyPollFormatter.buildResultCard(poll.applicant, yesVotes, noVotes, outcome))
        }

        if (outcome == PollOutcome.PASSED_FULL) clearQueueInternal() else scheduleNextPoll()
    }

    private fun didPollPass(yesVotes: Int, noVotes: Int): Boolean {
        if (yesVotes <= 0) return false
        return if (PartySettings.partyPollPassOnTie) yesVotes >= noVotes else yesVotes > noVotes
    }

    private fun isPartyFull(): Boolean {
        val currentParty = PartyWebSocket.myParty ?: return false
        return Party.effectiveMemberCount >= currentParty.players.max
    }

    private fun scheduleHypixelTimeout(poll: ActivePoll, timeout: Duration) {
        scheduleTimeout(poll, timeout) {
            if (clearIfActive(poll)) {
                Chat.sendMessage(TextUtils.rfupfLiteral("Hypixel poll for ${poll.applicant} timed out without a result.", TextColor.YELLOW))
                if (poll.isPartyFinder) Party.promptInvite(poll.applicant)
                scheduleNextPoll()
            }
        }
    }

    private fun clearIfActive(poll: ActivePoll): Boolean = synchronized(lock) {
        if (activePoll !== poll) return@synchronized false
        poll.timeoutJob?.cancel()
        poll.timeoutJob = null
        activePoll = null
        true
    }

    private fun scheduleTimeout(poll: ActivePoll, timeout: Duration, onTimeout: () -> Unit) {
        val scope = featureScope ?: return
        synchronized(lock) {
            poll.timeoutJob?.cancel()
            poll.timeoutJob = Coroutines.launch(scope) {
                delay(timeout)
                onTimeout()
            }
        }
    }

    private fun scheduleNextPoll() {
        val scope = featureScope ?: return
        synchronized(lock) {
            if (activePoll != null || queue.isEmpty()) return
            nextPollJob?.cancel()
            nextPollJob = Coroutines.launch(scope) {
                delay(NEXT_POLL_DELAY)
                val next = synchronized(lock) {
                    nextPollJob = null
                    if (activePoll != null) return@synchronized null
                    queue.removeFirstOrNull()
                }
                next?.let { startPoll(it) }
            }
        }
    }

    private fun clearQueueInternal() {
        synchronized(lock) {
            nextPollJob?.cancel()
            nextPollJob = null
            queue.clear()
        }
    }

    private fun cancelAllSilently() {
        synchronized(lock) {
            activePoll?.timeoutJob?.cancel()
            activePoll = null
            nextPollJob?.cancel()
            nextPollJob = null
            queue.clear()
        }
    }

    private fun resetState() {
        observedRfuPollUntil = Instant.DISTANT_PAST
        cancelAllSilently()
    }
}
