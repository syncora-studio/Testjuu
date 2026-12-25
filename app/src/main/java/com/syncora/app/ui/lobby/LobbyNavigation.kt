package com.syncora.app.ui.lobby

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.syncora.app.R
import com.syncora.app.ui.components.liquidGlass
import com.syncora.app.ui.components.tvFocusHalo
import com.syncora.app.ui.theme.LockEmerald

@Composable
internal fun PhoneLobbyNavigation(
    activeTab: Int,
    requestsBadgeCount: Int = 0,
    onSelectTab: (Int) -> Unit
) {
    val labels = listOf(
        stringResource(R.string.lobby_tab_rooms),
        stringResource(R.string.lobby_tab_browse),
        stringResource(R.string.lobby_tab_library),
        stringResource(R.string.lobby_tab_friends),
        stringResource(R.string.lobby_tab_history)
    )
    val icons = listOf(
        Icons.Outlined.Movie,
        Icons.Outlined.Language,
        Icons.Outlined.VideoLibrary,
        Icons.Outlined.People,
        Icons.Outlined.History
    )
    val tags = listOf("rooms", "browse", "library", "friends", "history")
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = Color.Transparent,
            shape = CircleShape,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .liquidGlass(shape = CircleShape, elevated = true)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                labels.forEachIndexed { index, label ->
                    val selected = activeTab == index
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .heightIn(min = 50.dp)
                            .clip(CircleShape)
                            .background(
                                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                                else Color.Transparent,
                                CircleShape
                            )
                            .tvFocusHalo(CircleShape)
                            .clickable { onSelectTab(index) }
                            .padding(vertical = 6.dp, horizontal = 2.dp)
                            .testTag("lobby_tab_${tags[index]}")
                    ) {
                        Box(contentAlignment = Alignment.TopEnd) {
                            Icon(
                                imageVector = icons[index],
                                contentDescription = label,
                                tint = if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            if (index == 3 && requestsBadgeCount > 0) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .background(LockEmerald, CircleShape)
                                )
                            }
                        }
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (selected) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun AdaptiveGlassSideRail(
    activeTab: Int,
    libraryCount: Int,
    friendsCount: Int,
    requestsBadgeCount: Int = 0,
    expanded: Boolean,
    isTv: Boolean = false,
    onSelectTab: (Int) -> Unit,
    onPrimaryAction: () -> Unit,
    primaryActionIsLibrary: Boolean
) {
    val labels = listOf(
        stringResource(R.string.lobby_tab_rooms),
        stringResource(R.string.lobby_tab_browse),
        if (libraryCount == 0) stringResource(R.string.lobby_tab_library)
        else stringResource(R.string.lobby_tab_library_count, libraryCount),
        if (friendsCount == 0) stringResource(R.string.lobby_tab_friends)
        else stringResource(R.string.lobby_tab_friends_count, friendsCount),
        stringResource(R.string.lobby_tab_history)
    )
    val icons = listOf(
        Icons.Outlined.Movie,
        Icons.Outlined.Language,
        Icons.Outlined.VideoLibrary,
        Icons.Outlined.People,
        Icons.Outlined.History
    )
    val tags = listOf("rooms", "browse", "library", "friends", "history")
    val railWidth = if (expanded) 224.dp else 76.dp

    Column(
        modifier = Modifier
            .fillMaxHeight()
            .width(railWidth)
            .padding(start = 10.dp, top = 10.dp, bottom = 10.dp)
            .liquidGlass(shape = RoundedCornerShape(24.dp), elevated = true)
            .padding(horizontal = if (expanded) 12.dp else 8.dp, vertical = 14.dp),
        horizontalAlignment = if (expanded) Alignment.Start else Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = if (expanded) 6.dp else 0.dp, vertical = 4.dp)
        ) {
            Image(
                painter = painterResource(R.drawable.ic_syncora_mark),
                contentDescription = stringResource(R.string.cd_app_logo),
                modifier = Modifier
                    .size(32.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest, RoundedCornerShape(9.dp))
                    .padding(4.dp)
            )
            if (expanded) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Button(
            onClick = onPrimaryAction,
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ),
            contentPadding = if (expanded) PaddingValues(horizontal = 16.dp, vertical = 0.dp) else PaddingValues(0.dp),
            modifier = Modifier
                .then(if (expanded) Modifier.fillMaxWidth() else Modifier.size(48.dp))
                .height(48.dp)
                .tvFocusHalo(CircleShape)
                .testTag(if (primaryActionIsLibrary) "add_library_fab" else "create_room_fab")
        ) {
            Icon(
                imageVector = if (primaryActionIsLibrary) Icons.Outlined.Movie else Icons.Outlined.Add,
                contentDescription = if (primaryActionIsLibrary) {
                    stringResource(R.string.library_add)
                } else {
                    stringResource(R.string.create_room)
                },
                modifier = Modifier.size(18.dp)
            )
            if (expanded) {
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (primaryActionIsLibrary) {
                        stringResource(R.string.library_add)
                    } else {
                        stringResource(R.string.create_room)
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        labels.forEachIndexed { index, label ->
            val selected = activeTab == index
            val itemShape = RoundedCornerShape(14.dp)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (expanded) Arrangement.spacedBy(12.dp) else Arrangement.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .heightIn(min = 48.dp)
                    .clip(itemShape)
                    .background(
                        if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                        else Color.Transparent,
                        itemShape
                    )
                    .border(
                        width = if (selected) 1.dp else 0.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
                        else Color.Transparent,
                        shape = itemShape
                    )
                    .tvFocusHalo(itemShape)
                    .clickable { onSelectTab(index) }
                    .padding(horizontal = if (expanded) 12.dp else 0.dp, vertical = 10.dp)
                    .testTag("lobby_tab_${tags[index]}")
            ) {
                Box(contentAlignment = Alignment.TopEnd) {
                    Icon(
                        imageVector = icons[index],
                        contentDescription = label,
                        tint = if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(if (isTv) 22.dp else 20.dp)
                    )
                    if (index == 3 && requestsBadgeCount > 0 && !expanded) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(LockEmerald, CircleShape)
                        )
                    }
                }
                if (expanded) {
                    Text(
                        text = label,
                        style = if (isTv) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (selected) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (index == 3 && requestsBadgeCount > 0) {
                        Surface(
                            color = LockEmerald,
                            shape = CircleShape
                        ) {
                            Text(
                                text = requestsBadgeCount.coerceAtMost(9).let {
                                    if (requestsBadgeCount > 9) "9+" else it.toString()
                                },
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF0A1410),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
