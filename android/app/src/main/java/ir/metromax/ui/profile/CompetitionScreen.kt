package ir.metromax.ui.profile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import ir.metromax.online.BoardEntry
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metromax.BuildConfig
import ir.metromax.R
import ir.metromax.data.settings.AppLocale
import ir.metromax.data.settings.shownTitle
import ir.metromax.model.AppLanguage
import ir.metromax.schedule.DateDisplay
import ir.metromax.profile.Avatars
import ir.metromax.profile.Feature
import ir.metromax.profile.Points
import ir.metromax.profile.PointsExchange
import ir.metromax.profile.Ranks
import ir.metromax.profile.Tier
import ir.metromax.profile.access
import ir.metromax.profile.can
import ir.metromax.schedule.JalaliDate
import ir.metromax.schedule.TehranClock
import ir.metromax.ui.components.Banner
import ir.metromax.ui.components.SectionCard
import ir.metromax.ui.components.SectionTitle
import ir.metromax.ui.theme.BoardAccent
import ir.metromax.ui.theme.BoardBg
import ir.metromax.ui.theme.BoardTrack
import ir.metromax.ui.theme.MetroYellow
import ir.metromax.ui.theme.OnBoard
import ir.metromax.ui.theme.OnBoardMuted
import ir.metromax.util.format.persianDigits

/**
 * The champions' competition: 100 ranks earned by riding and helping, the people at each
 * rank, and the yearly sponsored draw among them. Counts and the draw need the server.
 */
@Composable
fun CompetitionScreen(vm: ProfileViewModel) {
    val stats by vm.stats.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val standing by vm.standing.collectAsStateWithLifecycle()
    LaunchedEffect(profile.quizPoints, profile.missionPoints) { vm.refreshStats() }
    LaunchedEffect(profile.verified) { if (profile.can(Feature.RANKED)) vm.refreshBoard() }
    val pending by vm.pending.collectAsStateWithLifecycle()
    val board by vm.board.collectAsStateWithLifecycle()
    val points = ir.metromax.online.ShownPoints.main(standing?.points)
    val p = Ranks.progress(points)
    val today = JalaliDate.of(TehranClock.at(System.currentTimeMillis()).toLocalDate())

    val celebrate by vm.celebrate.collectAsStateWithLifecycle()
    celebrate?.let { level ->
        RankCelebration(
            Ranks.all[(level - 1).coerceIn(0, Ranks.COUNT - 1)],
            onDone = vm::celebrated
        )
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            val (a, b) = p.rank.tier.colors
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.large)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color(a).copy(alpha = 0.55f),
                                BoardBg,
                                BoardBg
                            )
                        )
                    )
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                RankEmblem(p.rank, 150.dp)
                Spacer(Modifier.height(8.dp))
                Text(
                    p.rank.shownTitle(),
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color(b),
                    textAlign = TextAlign.Center
                )
                Text(
                    stringResource(
                        R.string.rank_of_100_tier,
                        persianDigits(p.rank.level),
                        p.rank.tier.shownTitle()
                    ),
                    style = MaterialTheme.typography.titleSmall, color = OnBoard
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AvatarView(Avatars.get(profile.avatar), 34.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        profile.displayName.ifEmpty { stringResource(R.string.profile_guest) },
                        color = OnBoardMuted,
                        maxLines = 2,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (profile.access().pro) {
                        Spacer(Modifier.width(6.dp)); ProBadge()
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    pluralStringResource(R.plurals.rank_points, points, persianDigits(points)),
                    style = MaterialTheme.typography.titleLarge,
                    color = OnBoard
                )
                // The server's count is the final one; the phone's waits for its rides to be sent and checked.
                standing?.ridesInReview?.takeIf { it > 0 }?.let { n ->
                    Text(
                        pluralStringResource(R.plurals.standing_in_review, n, persianDigits(n)),
                        style = MaterialTheme.typography.bodySmall,
                        color = OnBoardMuted,
                        textAlign = TextAlign.Center
                    )
                }
                Text(
                    when {
                        pending > 0 -> pluralStringResource(
                            R.plurals.standing_waiting,
                            pending,
                            persianDigits(pending),
                        )
                        standing != null -> pluralStringResource(
                            R.plurals.standing_confirmed,
                            standing?.points ?: 0,
                            persianDigits(standing?.points ?: 0),
                        )
                        else -> stringResource(R.string.standing_pending)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = OnBoardMuted,
                    textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { p.fraction }, color = BoardAccent, trackColor = BoardTrack,
                    gapSize = 0.dp, drawStopIndicator = {},
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(CircleShape)
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    p.next?.let {
                        pluralStringResource(
                            R.plurals.rank_to_next,
                            p.pointsToNext,
                            persianDigits(p.pointsToNext),
                            it.shownTitle()
                        )
                    }
                        ?: stringResource(R.string.rank_top),
                    style = MaterialTheme.typography.bodySmall,
                    color = OnBoardMuted,
                    textAlign = TextAlign.Center,
                )
            }
        }
        item {
            // The yearly draw: among the people of each rank, gifts from the sponsor.
            Card(
                colors = CardDefaults.cardColors(containerColor = BoardBg),
                border = BorderStroke(2.dp, MetroYellow)
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Image(painterResource(Ranks.all.last().medal), null, Modifier.size(56.dp))
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            stringResource(R.string.lottery_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = BoardAccent
                        )
                        Text(
                            stringResource(
                                R.string.lottery_text,
                                if (AppLocale.current == AppLanguage.ENGLISH)
                                    DateDisplay.jalaliYearRange(today.year, AppLocale.current)
                                else persianDigits(today.year)
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = OnBoard
                        )
                    }
                }
            }
        }
        item {
            SectionCard(stringResource(R.string.rank_my_record)) {
                StatLine(R.string.stat_stations, stats.stations, Points.STATION)
                StatLine(R.string.stat_new_stations, stats.distinctStations, Points.NEW_STATION)
                StatLine(R.string.stat_trips, stats.trips, Points.TRIP)
                // Survey marks earn points only in the admin edition (owner, Dec 2026).
                if (BuildConfig.ADMIN_EDITION) StatLine(
                    R.string.stat_data,
                    stats.dataPoints,
                    Points.DATA
                )
                StatLine(R.string.stat_reviews, stats.reviews, Points.REVIEW)
                StatLine(R.string.stat_shops, stats.shops, Points.SHOP)
                StatLine(R.string.stat_quiz, stats.quizPoints, 1)
                StatLine(R.string.stat_missions, stats.missionPoints, 1)
                StatLine(R.string.stat_lines, stats.lines, Points.LINE)
                // The daily cap on ride points (as the server counts them): what the lines above add up to beyond it.
                val capped =
                    stats.stations * Points.STATION + stats.distinctStations * Points.NEW_STATION + stats.trips * Points.TRIP -
                            (stats.ridePoints ?: Int.MAX_VALUE)
                if (capped > 0) Text(
                    pluralStringResource(R.plurals.stat_daily_cap, capped, persianDigits(capped)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
        item {
            val note by vm.exchangeNote.collectAsStateWithLifecycle()
            ExchangeCard(standing?.pointsLeft, note, onExchange = vm::exchangePointsForDay)
        }
        // Rides count for everybody, the real competition only for the verified (owner, Dec 2026).
        if (!profile.can(Feature.RANKED)) item { Banner(stringResource(R.string.competition_unverified)) }
        when {
            !profile.can(Feature.RANKED) -> Unit
            board == null -> item { Banner(stringResource(R.string.rank_leaderboard_offline)) }
            board!!.isEmpty() -> item { Banner(stringResource(R.string.rank_leaderboard_empty)) }
            else -> item {
                SectionCard(stringResource(R.string.rank_leaderboard_title)) {
                    LiveStandings(board.orEmpty())
                }
            }
        }
        Tier.entries.forEach { tier ->
            item(key = "t" + tier.name) {
                SectionTitle(
                    stringResource(
                        R.string.rank_tier_header,
                        tier.shownTitle()
                    )
                )
            }
            items(Ranks.all.filter { it.tier == tier }, key = { it.level }) { r ->
                val reached = points >= r.minPoints
                val current = r.level == p.rank.level
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (current) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                    ),
                    border = BorderStroke(
                        if (current) 2.dp else 1.dp,
                        if (current) MetroYellow else MaterialTheme.colorScheme.outlineVariant
                    ),
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RankEmblem(r, 56.dp, locked = !reached)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(r.shownTitle(), style = MaterialTheme.typography.titleSmall)
                            Text(
                                pluralStringResource(
                                    R.plurals.rank_points,
                                    r.minPoints,
                                    persianDigits(r.minPoints),
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        // People at this rank: from the server; here only "you" is known.
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                stringResource(R.string.rank_people),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                if (current) stringResource(R.string.rank_you) else "—",
                                style = MaterialTheme.typography.titleSmall
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatLine(label: Int, count: Int, each: Int) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            stringResource(label),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        Text(persianDigits(count), style = MaterialTheme.typography.titleSmall)
        Text(
            "  × " + persianDigits(each),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * Points for days of Pro: every [PointsExchange.POINTS_PER_DAY] points buy one day (owner, Nov 2026). The rank keeps
 * every point; only those not exchanged yet can be spent.
 */
@Composable
private fun ExchangeCard(serverBalance: Int?, note: Int?, onExchange: () -> Unit) {
    // Exchanged on the server, from the points it confirmed: the Pro then holds everywhere, not only on this phone.
    val balance = serverBalance ?: 0
    SectionCard(stringResource(R.string.exchange_title)) {
        Text(
            pluralStringResource(
                R.plurals.exchange_rate,
                PointsExchange.POINTS_PER_DAY,
                persianDigits(PointsExchange.POINTS_PER_DAY),
            ),
            style = MaterialTheme.typography.bodyMedium
        )
        Text(serverBalance?.let { stringResource(R.string.exchange_balance, persianDigits(it)) }
            ?: stringResource(R.string.exchange_waiting),
            style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 6.dp))
        note?.let {
            Text(
                stringResource(it),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        Button(
            onClick = { onExchange() }, enabled = balance >= PointsExchange.POINTS_PER_DAY,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp)
        ) {
            Text(
                pluralStringResource(
                    R.plurals.exchange_action,
                    PointsExchange.POINTS_PER_DAY,
                    persianDigits(PointsExchange.POINTS_PER_DAY),
                ), textAlign = TextAlign.Center
            )
        }
        if (serverBalance != null && balance < PointsExchange.POINTS_PER_DAY) Text(
            pluralStringResource(
                R.plurals.exchange_short,
                PointsExchange.POINTS_PER_DAY - balance,
                persianDigits(PointsExchange.POINTS_PER_DAY - balance)
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

private const val VISIBLE_PLACES = 5

/** Bound the inner scroll viewport so the remaining competition sections stay within reach. */
@Composable
internal fun LiveStandings(entries: List<BoardEntry>) {
    val anonymous = stringResource(R.string.rank_board_anonymous)
    val youLabel = stringResource(R.string.rank_leaderboard_you)
    val typography = MaterialTheme.typography
    val rowHeight = with(LocalDensity.current) {
        maxOf(36.dp, typography.titleSmall.lineHeight.toDp() +
            typography.labelMedium.lineHeight.toDp()) + 16.dp
    }
    LazyColumn(Modifier.height(rowHeight * minOf(entries.size, VISIBLE_PLACES))) {
        items(entries) { row ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(rowHeight).padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    persianDigits(row.place),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.width(36.dp),
                )
                Image(
                    painterResource(Avatars.drawable(row.avatarId)),
                    contentDescription = null,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape),
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        when {
                            row.me -> youLabel
                            row.name.isNotBlank() -> row.name
                            else -> anonymous
                        },
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        pluralStringResource(
                            R.plurals.rank_points,
                            row.points,
                            persianDigits(row.points),
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
