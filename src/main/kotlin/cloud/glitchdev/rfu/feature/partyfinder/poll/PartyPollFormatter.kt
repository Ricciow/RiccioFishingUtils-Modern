package cloud.glitchdev.rfu.feature.partyfinder.poll

import cloud.glitchdev.rfu.constants.text.TextColor
import cloud.glitchdev.rfu.constants.text.TextEffects
import cloud.glitchdev.rfu.constants.text.TextStyle
import cloud.glitchdev.rfu.utils.TextUtils
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.chat.Style

internal object PartyPollFormatter {
    private const val DIVIDER = "-----------------------------------------------------"

    fun formatStartMessage(applicant: String, durationSeconds: Int): String =
        "[RFUPF] Poll: Invite $applicant to the party? Type y/n in party chat (${durationSeconds}s)"

    fun formatResultMessage(applicant: String, yesVotes: Int, noVotes: Int, outcome: PollOutcome): String =
        when (outcome) {
            PollOutcome.PASSED -> "[RFUPF] Poll passed for $applicant (Yes: $yesVotes, No: $noVotes) - Inviting!"
            PollOutcome.PASSED_FULL -> "[RFUPF] Poll passed for $applicant (Yes: $yesVotes, No: $noVotes), but the party is already full."
            PollOutcome.REJECTED -> "[RFUPF] Poll rejected for $applicant (Yes: $yesVotes, No: $noVotes)."
            PollOutcome.NO_VOTES -> "[RFUPF] Poll ended for $applicant with no votes."
        }

    fun buildPollCard(sender: String, applicant: String, durationSeconds: String): Component {
        val text = dividerLine().append("\n")
        text.append(
            TextUtils.rfupfLiteral(
                "$sender ${TextColor.GOLD}started a party poll! ${TextColor.GRAY}(${durationSeconds}s)\n",
                TextStyle(TextColor.YELLOW, TextEffects.BOLD)
            )
        )
        text.append(Component.literal("${TextColor.GOLD}Invite "))
        text.append(clickableApplicant(applicant))
        text.append(Component.literal("${TextColor.GOLD} to the party?\n"))
        text.append(voteButton("[Yes]", TextColor.LIGHT_GREEN, "Vote Yes (/pc y)", "/rfupoll vote y"))
        text.append(Component.literal("  "))
        text.append(voteButton("[No]", TextColor.LIGHT_RED, "Vote No (/pc n)", "/rfupoll vote n"))
        return text.append("\n").append(dividerLine())
    }

    fun buildResultCard(applicant: String, yesVotes: Int, noVotes: Int, outcome: PollOutcome): Component {
        val text = dividerLine().append("\n")
        when (outcome) {
            PollOutcome.PASSED -> {
                text.append(TextUtils.rfupfLiteral("Poll passed! ", TextStyle(TextColor.LIGHT_GREEN, TextEffects.BOLD)))
                text.append(Component.literal("${TextColor.GOLD}Inviting "))
                text.append(clickableApplicant(applicant))
                text.append(Component.literal("${TextColor.GOLD}...\n"))
                text.append(voteSummaryLine(yesVotes, noVotes))
            }
            PollOutcome.PASSED_FULL -> {
                text.append(TextUtils.rfupfLiteral("Poll passed for ", TextStyle(TextColor.YELLOW, TextEffects.BOLD)))
                text.append(clickableApplicant(applicant))
                text.append(Component.literal("${TextColor.YELLOW}, but the party is full!\n"))
                text.append(voteSummaryLine(yesVotes, noVotes))
            }
            PollOutcome.REJECTED -> {
                text.append(TextUtils.rfupfLiteral("Poll rejected for ", TextStyle(TextColor.LIGHT_RED, TextEffects.BOLD)))
                text.append(clickableApplicant(applicant))
                text.append(Component.literal("${TextColor.LIGHT_RED}!\n"))
                text.append(voteSummaryLine(yesVotes, noVotes))
            }
            PollOutcome.NO_VOTES -> {
                text.append(TextUtils.rfupfLiteral("Poll ended for ", TextStyle(TextColor.YELLOW, TextEffects.BOLD)))
                text.append(clickableApplicant(applicant))
                text.append(Component.literal("${TextColor.YELLOW} with no votes."))
            }
        }
        return text.append("\n").append(dividerLine())
    }

    private fun dividerLine() = Component.literal("${TextColor.CYAN}${TextEffects.STRIKE}$DIVIDER")

    private fun voteSummaryLine(yesVotes: Int, noVotes: Int) = Component.literal(
        "${TextColor.LIGHT_GREEN}Yes: ${TextEffects.BOLD}$yesVotes" +
            "${TextColor.DARK_GRAY}  |  " +
            "${TextColor.LIGHT_RED}No: ${TextEffects.BOLD}$noVotes"
    )

    private fun clickableApplicant(applicant: String): Component =
        Component.literal("${TextColor.YELLOW}${TextEffects.BOLD}$applicant")
            .withStyle(
                Style.EMPTY
                    .withHoverEvent(HoverEvent.ShowText(Component.literal("${TextColor.YELLOW}Click to run /pv $applicant")))
                    .withClickEvent(ClickEvent.RunCommand("/pv $applicant"))
            )

    private fun voteButton(label: String, color: TextColor, hover: String, command: String): Component =
        Component.literal("$color${TextEffects.BOLD}$label")
            .withStyle(
                Style.EMPTY
                    .withHoverEvent(HoverEvent.ShowText(Component.literal("$color$hover")))
                    .withClickEvent(ClickEvent.RunCommand(command))
            )
}
