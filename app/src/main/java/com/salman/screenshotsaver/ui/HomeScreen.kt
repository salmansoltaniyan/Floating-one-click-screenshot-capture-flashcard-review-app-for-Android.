package com.salman.screenshotsaver.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.salman.screenshotsaver.BuildConfig
import com.salman.screenshotsaver.R
import com.salman.screenshotsaver.capture.CaptureSessionState
import com.salman.screenshotsaver.data.CardFolder
import com.salman.screenshotsaver.data.CardSortOrder
import com.salman.screenshotsaver.data.QuestionCard
import com.salman.screenshotsaver.data.formatCardDateTime
import com.salman.screenshotsaver.data.sortCards
import com.salman.screenshotsaver.ui.theme.color

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    allCards: List<QuestionCard>,
    selectedFolder: CardFolder?,
    onSelectFolder: (CardFolder?) -> Unit,
    sortOrder: CardSortOrder,
    onSelectSortOrder: (CardSortOrder) -> Unit,
    captureState: CaptureSessionState,
    hasOverlayPermission: Boolean,
    hasNotificationPermission: Boolean,
    hasBatteryUnrestricted: Boolean,
    hasUpdateAvailable: Boolean,
    onCheckUpdate: () -> Unit,
    onRequestOverlayPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onRequestBatteryUnrestricted: () -> Unit,
    onStartCapture: () -> Unit,
    onResumeCapture: () -> Unit,
    onStopCapture: () -> Unit,
    onOpenCard: (QuestionCard) -> Unit,
    onMarkReviewed: (cardId: Long) -> Unit,
    onResetAllReviews: () -> Unit,
    onMergeCards: (sourceCardIds: List<Long>, targetCardId: Long) -> Unit,
    onDeleteCards: (cardIds: List<Long>) -> Unit
) {
    val visibleCards = remember(allCards, selectedFolder, sortOrder) {
        val filtered = if (selectedFolder == null) allCards else allCards.filter { it.folder == selectedFolder }
        sortCards(filtered, sortOrder)
    }

    val counts = remember(allCards) {
        mapOf(
            CardFolder.HIGH to allCards.count { it.folder == CardFolder.HIGH },
            CardFolder.MEDIUM to allCards.count { it.folder == CardFolder.MEDIUM },
            CardFolder.LEARNED to allCards.count { it.folder == CardFolder.LEARNED }
        )
    }

    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(setOf<Long>()) }
    var showMergeConfirm by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showResetAllReviewsConfirm by remember { mutableStateOf(false) }
    val hasAnyReviews = remember(allCards) { allCards.any { it.reviewCount > 0 } }

    fun exitSelection() {
        selectionMode = false
        selectedIds = emptySet()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                title = {
                    if (selectionMode) {
                        Text(
                            text = "${selectedIds.size} انتخاب",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else {
                        Column {
                            Text(
                                text = "مرور سوالات",
                                fontWeight = FontWeight.Bold,
                                fontSize = 20.sp
                            )
                            Text(
                                text = if (allCards.isEmpty()) {
                                    "نسخه ${BuildConfig.VERSION_NAME}"
                                } else {
                                    "${allCards.size} کارت · نسخه ${BuildConfig.VERSION_NAME}"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    if (selectionMode) {
                        TextButton(
                            onClick = { showDeleteConfirm = true },
                            enabled = selectedIds.isNotEmpty(),
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            )
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_delete),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text("حذف", fontWeight = FontWeight.Bold)
                        }
                        if (allCards.size >= 2) {
                            TextButton(
                                onClick = { showMergeConfirm = true },
                                enabled = selectedIds.size >= 2
                            ) {
                                Text("ادغام", fontWeight = FontWeight.Bold)
                            }
                        }
                        IconButton(onClick = { exitSelection() }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_close),
                                contentDescription = "لغو انتخاب"
                            )
                        }
                    } else {
                        if (allCards.isNotEmpty()) {
                            TextButton(onClick = { selectionMode = true }) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_check),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("انتخاب")
                            }
                        }
                        IconButton(onClick = onCheckUpdate) {
                            Box {
                                Icon(
                                    painter = painterResource(R.drawable.ic_update),
                                    contentDescription = "بررسی آپدیت"
                                )
                                if (hasUpdateAvailable) {
                                    Box(
                                        modifier = Modifier
                                            .size(9.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFFDC2626))
                                            .align(Alignment.TopEnd)
                                    )
                                }
                            }
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            // Session Control Card
            SessionControlCard(
                captureState = captureState,
                hasOverlayPermission = hasOverlayPermission,
                hasNotificationPermission = hasNotificationPermission,
                hasBatteryUnrestricted = hasBatteryUnrestricted,
                onRequestOverlayPermission = onRequestOverlayPermission,
                onRequestNotificationPermission = onRequestNotificationPermission,
                onRequestBatteryUnrestricted = onRequestBatteryUnrestricted,
                onStartCapture = onStartCapture,
                onResumeCapture = onResumeCapture,
                onStopCapture = onStopCapture
            )

            // Folder filter chips + sort button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedFolder == null,
                        onClick = { onSelectFolder(null) },
                        label = { Text("همه (${allCards.size})") }
                    )
                    CardFolder.entries.forEach { folder ->
                        val folderColor = folder.color()
                        val count = counts[folder] ?: 0
                        FilterChip(
                            selected = selectedFolder == folder,
                            onClick = { onSelectFolder(folder) },
                            leadingIcon = {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(folderColor)
                                )
                            },
                            label = { Text("${folder.label} ($count)") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = folderColor.copy(alpha = 0.16f),
                                selectedLabelColor = folderColor
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                Box {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                        )
                    ) {
                        IconButton(
                            onClick = { showSortMenu = true },
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_sort),
                                contentDescription = "مرتب‌سازی",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = showSortMenu,
                        onDismissRequest = { showSortMenu = false }
                    ) {
                        CardSortOrder.entries.forEach { option ->
                            val selected = option == sortOrder
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = option.label,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        }
                                    )
                                },
                                leadingIcon = if (selected) {
                                    {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_check),
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                } else {
                                    null
                                },
                                onClick = {
                                    onSelectSortOrder(option)
                                    showSortMenu = false
                                }
                            )
                        }
                        if (hasAnyReviews) {
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "صفر کردن همه مرورها",
                                        color = MaterialTheme.colorScheme.error,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_undo),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                onClick = {
                                    showSortMenu = false
                                    showResetAllReviewsConfirm = true
                                }
                            )
                        }
                    }
                }
            }

            if (selectionMode) {
                Text(
                    text = "کارت‌های مورد نظر را انتخاب کنید و «حذف» یا «ادغام» (۲ کارت به بالا) را بزنید.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            if (visibleCards.isEmpty()) {
                EmptyStateBox(
                    hasAnyCards = allCards.isNotEmpty(),
                    selectedFolder = selectedFolder
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(visibleCards, key = { it.id }) { card ->
                        val isSelected = card.id in selectedIds
                        val isActiveInOverlay = captureState.isRunning && captureState.activeCardId == card.id
                        QuestionCardTile(
                            card = card,
                            isSelected = isSelected,
                            isActiveInOverlay = isActiveInOverlay,
                            selectionMode = selectionMode,
                            onClick = {
                                if (selectionMode) {
                                    selectedIds = if (isSelected) {
                                        selectedIds - card.id
                                    } else {
                                        selectedIds + card.id
                                    }
                                } else {
                                    onOpenCard(card)
                                }
                            },
                            onLongClick = {
                                if (!selectionMode) {
                                    selectionMode = true
                                    selectedIds = setOf(card.id)
                                }
                            },
                            onMarkReviewed = { onMarkReviewed(card.id) }
                        )
                    }
                }
            }
        }
    }

    if (showResetAllReviewsConfirm) {
        AlertDialog(
            onDismissRequest = { showResetAllReviewsConfirm = false },
            title = { Text("صفر کردن همه مرورها") },
            text = { Text("تعداد دفعات مرور تمام کارت‌ها صفر شود؟ (هیچ عکس یا کارتی حذف نمی‌شود.)") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        onResetAllReviews()
                        showResetAllReviewsConfirm = false
                    }
                ) {
                    Text("صفر کن")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetAllReviewsConfirm = false }) { Text("لغو") }
            }
        )
    }

    if (showDeleteConfirm && selectedIds.isNotEmpty()) {
        val chosen = allCards.filter { it.id in selectedIds }
        val totalImages = chosen.sumOf { it.images.size }
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = {
                Text(
                    if (chosen.size == 1) "حذف کارت #${chosen.first().number}"
                    else "حذف ${chosen.size} کارت"
                )
            },
            text = {
                Text(
                    if (chosen.size == 1) {
                        "آیا مطمئن هستید که این کارت و تمام $totalImages عکس آن حذف شوند؟"
                    } else {
                        "آیا مطمئن هستید که ${chosen.size} کارت انتخاب‌شده (مجموعاً $totalImages عکس) حذف شوند؟"
                    }
                )
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        onDeleteCards(chosen.map { it.id })
                        showDeleteConfirm = false
                        exitSelection()
                    }
                ) {
                    Text("حذف")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("لغو")
                }
            }
        )
    }

    if (showMergeConfirm && selectedIds.size >= 2) {
        val chosen = allCards.filter { it.id in selectedIds }.sortedBy { it.number }
        val target = chosen.first()
        val sources = chosen.drop(1)
        AlertDialog(
            onDismissRequest = { showMergeConfirm = false },
            title = { Text("ادغام کارت‌ها") },
            text = {
                Text(
                    "تمام عکس‌های کارت‌های انتخاب‌شده داخل کارت #${target.number} (مجموعاً ${chosen.sumOf { it.images.size }} عکس) ادغام می‌شوند."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onMergeCards(sources.map { it.id }, target.id)
                        showMergeConfirm = false
                        exitSelection()
                    }
                ) {
                    Text("تأیید ادغام")
                }
            },
            dismissButton = {
                TextButton(onClick = { showMergeConfirm = false }) {
                    Text("لغو")
                }
            }
        )
    }
}

@Composable
private fun SessionControlCard(
    captureState: CaptureSessionState,
    hasOverlayPermission: Boolean,
    hasNotificationPermission: Boolean,
    hasBatteryUnrestricted: Boolean,
    onRequestOverlayPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onRequestBatteryUnrestricted: () -> Unit,
    onStartCapture: () -> Unit,
    onResumeCapture: () -> Unit,
    onStopCapture: () -> Unit
) {
    val isPaused = captureState.isRunning && captureState.isPausedNeedsPermission
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = when {
                isPaused -> Color(0xFFF59E0B).copy(alpha = 0.14f)
                captureState.isRunning -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
                else -> MaterialTheme.colorScheme.surface
            }
        ),
        border = when {
            isPaused -> BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.6f))
            captureState.isRunning -> BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f))
            else -> null
        },
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            if (isPaused) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFF59E0B))
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "آماده ادامه (بعد از قفل صفحه)",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleSmall
                        )
                        val status = if (captureState.activeCardNumber == null) {
                            "برای ادامه ضبط، روی دکمه شناور یا «ادامه» بزنید"
                        } else {
                            "کارت فعال: #${captureState.activeCardNumber} (${captureState.activeImageCount} عکس)"
                        }
                        Text(
                            text = status,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onResumeCapture,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF16A34A),
                            contentColor = Color.White
                        ),
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_play),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("ادامه ضبط", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = onStopCapture,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("توقف")
                    }
                }
            } else if (captureState.isRunning) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFEF4444))
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "دکمه شناور فعال است",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleSmall
                        )
                        val status = if (captureState.activeCardNumber == null) {
                            "برای اولین اسکرین‌شات روی یکی از دکمه‌های شناور بزنید"
                        } else {
                            "کارت فعال: #${captureState.activeCardNumber} (${captureState.activeImageCount} عکس) · این جلسه: ${captureState.sessionCaptures} عکس"
                        }
                        Text(
                            text = status,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Button(
                        onClick = onStopCapture,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFDC2626),
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_stop),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("توقف")
                    }
                }
            } else {
                if (!hasOverlayPermission || !hasNotificationPermission || !hasBatteryUnrestricted) {
                    Text(
                        text = "تنظیمات پیشنهادی برای ماندن دکمه روی صفحه:",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!hasOverlayPermission) {
                            FilledTonalButton(
                                onClick = onRequestOverlayPermission,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("نمایش روی اپ‌ها", fontSize = 12.sp, maxLines = 1)
                            }
                        }
                        if (!hasNotificationPermission) {
                            OutlinedButton(
                                onClick = onRequestNotificationPermission,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("اعلان", fontSize = 12.sp, maxLines = 1)
                            }
                        }
                        if (!hasBatteryUnrestricted) {
                            OutlinedButton(
                                onClick = onRequestBatteryUnrestricted,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("بدون محدودیت باتری", fontSize = 12.sp, maxLines = 1)
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }

                Button(
                    onClick = if (hasOverlayPermission) onStartCapture else onRequestOverlayPermission,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (hasOverlayPermission) Color(0xFF16A34A) else MaterialTheme.colorScheme.primary
                    )
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_play),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (hasOverlayPermission) {
                            "شروع ضبط با دکمه شناور"
                        } else {
                            "فعال‌سازی نمایش روی اپ‌های دیگر"
                        },
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "آبی = همین کارت  ·  سبز = کارت جدید  ·  لمس شماره = کوچک‌کردن",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "در کادر تأیید اندروید گزینه «Entire screen / کل صفحه» را بزنید تا هنگام رفتن به اپ هوش مصنوعی هم عکس بگیرد.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 18.sp
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QuestionCardTile(
    card: QuestionCard,
    isSelected: Boolean,
    isActiveInOverlay: Boolean,
    selectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMarkReviewed: () -> Unit
) {
    val coverPath = card.images.firstOrNull()?.filePath
    val bitmap = rememberLocalImageBitmap(filePath = coverPath, maxSizePx = 540)
    val folderColor = card.folder.color()

    val borderStroke = when {
        isSelected -> BorderStroke(2.5.dp, MaterialTheme.colorScheme.primary)
        isActiveInOverlay -> BorderStroke(2.dp, Color(0xFF2563EB))
        else -> null
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = borderStroke,
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.78f)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap,
                        contentDescription = "کارت ${card.number}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_gallery),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.size(36.dp)
                        )
                    }
                }

                // Subtle bottom gradient for badge readability
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f))
                            )
                        )
                )

                // Card number badge
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color.Black.copy(alpha = 0.65f),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                ) {
                    Text(
                        text = "#${card.number}",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }

                // Selection indicator or active overlay dot
                if (selectionMode) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.45f)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSelected) {
                            Icon(
                                painter = painterResource(R.drawable.ic_check),
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                } else if (isActiveInOverlay) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xFF2563EB),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                    ) {
                        Text(
                            text = "فعال",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                // Photo count badge
                Text(
                    text = "${card.images.size} عکس",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                )
            }

            // Bottom metadata bar
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(folderColor)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = card.folder.label,
                        color = folderColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                        text = formatCardDateTime(card.lastImageTime),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 10.sp,
                        maxLines = 1
                    )
                }

                if (card.note.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = card.note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))
                val reviewed = card.reviewCount > 0
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (reviewed) {
                        Color(0xFF16A34A).copy(alpha = 0.14f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .combinedClickable(
                            enabled = !selectionMode,
                            onClick = onMarkReviewed,
                            onLongClick = onLongClick
                        )
                ) {
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 6.dp)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_check),
                            contentDescription = null,
                            tint = if (reviewed) Color(0xFF15803D) else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "مرور شد (${card.reviewCount})",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (reviewed) Color(0xFF15803D) else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyStateBox(
    hasAnyCards: Boolean,
    selectedFolder: CardFolder?
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(64.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(
                            if (hasAnyCards) R.drawable.ic_folder else R.drawable.ic_camera_add
                        ),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(30.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = if (hasAnyCards && selectedFolder != null) {
                    "کارتی در پوشه «${selectedFolder.label}» نیست"
                } else {
                    "هنوز هیچ کارتی ذخیره نشده"
                },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (hasAnyCards) {
                    "می‌توانید از نوار بالا پوشه دیگری انتخاب کنید یا سطح اهمیت کارت‌ها را تغییر دهید."
                } else {
                    "دکمه «شروع ضبط با دکمه شناور» را بزنید، وارد اپ رانندگی شوید و با دکمه «کارت جدید» یا «همین کارت» اسکرین‌شات بگیرید."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                lineHeight = 20.sp
            )
        }
    }
}
