package com.salman.screenshotsaver.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.salman.screenshotsaver.R
import com.salman.screenshotsaver.data.CardFolder
import com.salman.screenshotsaver.data.CardImage
import com.salman.screenshotsaver.data.QuestionCard
import com.salman.screenshotsaver.data.formatCardDateTime
import com.salman.screenshotsaver.ui.theme.color
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewScreen(
    card: QuestionCard,
    allCards: List<QuestionCard>,
    canGoPrevious: Boolean,
    canGoNext: Boolean,
    isCaptureRunning: Boolean,
    isActiveInOverlay: Boolean,
    onBack: () -> Unit,
    onPreviousCard: () -> Unit,
    onNextCard: () -> Unit,
    onChangeFolder: (CardFolder) -> Unit,
    onMarkReviewed: () -> Unit,
    onResetReview: () -> Unit,
    onSaveNote: (String) -> Unit,
    onDeleteCard: () -> Unit,
    onDeleteImage: (CardImage) -> Unit,
    onMoveImageToCard: (imageId: Long, targetCardId: Long) -> Unit,
    onMergeIntoCard: (targetCardId: Long) -> Unit,
    onAddFromGallery: () -> Unit,
    onActivateInOverlay: () -> Unit
) {
    val images = card.images
    val pagerState = rememberPagerState(
        initialPage = 0,
        pageCount = { images.size.coerceAtLeast(1) }
    )
    val scope = rememberCoroutineScope()

    // Reset to first page (question screenshot) when switching to another card.
    LaunchedEffect(card.id) {
        if (pagerState.currentPage != 0) {
            pagerState.scrollToPage(0)
        }
    }

    // Clamp current page safely when deleting the last image.
    LaunchedEffect(images.size) {
        if (images.isNotEmpty() && pagerState.currentPage >= images.size) {
            pagerState.scrollToPage(images.lastIndex)
        }
    }

    val safeCurrentIndex = pagerState.currentPage.coerceIn(0, (images.size - 1).coerceAtLeast(0))
    val currentImage = images.getOrNull(safeCurrentIndex)

    var showDeleteCardDialog by remember { mutableStateOf(false) }
    var showDeleteImageDialog by remember { mutableStateOf(false) }
    var showNoteDialog by remember { mutableStateOf(false) }
    var showMoveImageDialog by remember { mutableStateOf(false) }
    var showMergeDialog by remember { mutableStateOf(false) }
    var showResetReviewDialog by remember { mutableStateOf(false) }

    val otherCards = remember(allCards, card.id) {
        allCards.filter { it.id != card.id }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_chevron_right),
                            contentDescription = "بازگشت"
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = "کارت #${card.number}",
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                        if (images.isNotEmpty() && currentImage != null) {
                            Text(
                                text = "عکس ${safeCurrentIndex + 1} از ${images.size}  ·  ${formatCardDateTime(currentImage.createdAt)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onAddFromGallery) {
                        Icon(
                            painter = painterResource(R.drawable.ic_gallery),
                            contentDescription = "افزودن عکس از گالری"
                        )
                    }
                    if (otherCards.isNotEmpty()) {
                        IconButton(onClick = { showMergeDialog = true }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_merge),
                                contentDescription = "ادغام با کارت دیگر"
                            )
                        }
                    }
                    IconButton(onClick = { showDeleteCardDialog = true }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_delete),
                            contentDescription = "حذف کارت",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(Color(0xFF0B1120))
        ) {
            // Main swipeable & zoomable screenshot area
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                if (images.isNotEmpty()) {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize(),
                        key = { index -> images.getOrNull(index)?.id ?: index }
                    ) { page ->
                        val img = images.getOrNull(page)
                        if (img != null) {
                            ZoomableScreenshot(filePath = img.filePath)
                        }
                    }

                    // Page badge (top-center)
                    if (images.size > 1) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color.Black.copy(alpha = 0.55f),
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 10.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                repeat(images.size) { index ->
                                    Box(
                                        modifier = Modifier
                                            .size(if (index == safeCurrentIndex) 8.dp else 6.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (index == safeCurrentIndex) Color.White
                                                else Color.White.copy(alpha = 0.35f)
                                            )
                                    )
                                }
                            }
                        }
                    }

                    // Quick actions for the currently shown image
                    if (currentImage != null) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (otherCards.isNotEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = Color.Black.copy(alpha = 0.62f),
                                    modifier = Modifier.clickable { showMoveImageDialog = true }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_move),
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "انتقال عکس",
                                            color = Color.White,
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0xCC991B1B),
                                modifier = Modifier.clickable { showDeleteImageDialog = true }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_delete),
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "حذف عکس",
                                        color = Color.White,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Bottom control panel
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                shadowElevation = 8.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Thumbnail strip (when more than 1 screenshot)
                    if (images.size > 1) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(horizontal = 2.dp)
                        ) {
                            itemsIndexed(images, key = { _, it -> it.id }) { index, img ->
                                val thumb = rememberLocalImageBitmap(img.filePath, maxSizePx = 240)
                                val isCurrent = index == safeCurrentIndex
                                Box(
                                    modifier = Modifier
                                        .size(width = 50.dp, height = 66.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .border(
                                            width = if (isCurrent) 2.dp else 1.dp,
                                            color = if (isCurrent) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.surfaceVariant
                                            },
                                            shape = RoundedCornerShape(8.dp)
                                        )
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                        .clickable {
                                            scope.launch { pagerState.animateScrollToPage(index) }
                                        }
                                ) {
                                    if (thumb != null) {
                                        Image(
                                            bitmap = thumb,
                                            contentDescription = "تصویر ${index + 1}",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .background(
                                                Color.Black.copy(alpha = 0.65f),
                                                RoundedCornerShape(topStart = 6.dp)
                                            )
                                            .padding(horizontal = 4.dp, vertical = 1.dp)
                                    ) {
                                        Text(
                                            text = "${index + 1}",
                                            color = Color.White,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Folder / importance selector
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CardFolder.entries.forEach { folder ->
                            val selected = card.folder == folder
                            val fColor = folder.color()
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) fColor else fColor.copy(alpha = 0.1f),
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) fColor else fColor.copy(alpha = 0.35f)
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp)
                                    .clickable { onChangeFolder(folder) }
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (selected) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_check),
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                    }
                                    Text(
                                        text = folder.label,
                                        color = if (selected) Color.White else fColor,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                }
                            }
                        }
                    }

                    // Note row
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showNoteDialog = true }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_edit),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = card.note.ifBlank { "افزودن یادداشت یا نکته سوال..." },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (card.note.isBlank()) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Activate card on floating widget (only when session is active)
                    if (isCaptureRunning) {
                        FilledTonalButton(
                            onClick = onActivateInOverlay,
                            enabled = !isActiveInOverlay,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = if (isActiveInOverlay) {
                                    "این کارت روی دکمه شناور فعال است"
                                } else {
                                    "افزودن عکس‌های جدید به همین کارت در دکمه شناور"
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    // Mark reviewed button with counter (+ optional reset icon)
                    val reviewed = card.reviewCount > 0
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledTonalButton(
                            onClick = onMarkReviewed,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = if (reviewed) {
                                    Color(0xFF16A34A).copy(alpha = 0.16f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                contentColor = if (reviewed) {
                                    Color(0xFF15803D)
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_check),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "مرور شد (${card.reviewCount})",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                        if (reviewed) {
                            OutlinedButton(
                                onClick = { showResetReviewDialog = true },
                                contentPadding = PaddingValues(0.dp),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.size(width = 44.dp, height = 40.dp)
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_undo),
                                    contentDescription = "صفر کردن تعداد مرور",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    // Previous / Next Card navigation
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onPreviousCard,
                            enabled = canGoPrevious,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_chevron_right),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Text("سوال قبلی")
                        }
                        Button(
                            onClick = onNextCard,
                            enabled = canGoNext,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("سوال بعدی")
                            Spacer(modifier = Modifier.width(2.dp))
                            Icon(
                                painter = painterResource(R.drawable.ic_chevron_left),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showResetReviewDialog) {
        AlertDialog(
            onDismissRequest = { showResetReviewDialog = false },
            title = { Text("صفر کردن تعداد مرور") },
            text = { Text("تعداد دفعات مرور کارت #${card.number} از ${card.reviewCount} به 0 برگردد؟") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        onResetReview()
                        showResetReviewDialog = false
                    }
                ) {
                    Text("صفر کن")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetReviewDialog = false }) { Text("لغو") }
            }
        )
    }

    if (showDeleteCardDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteCardDialog = false },
            title = { Text("حذف کارت #${card.number}") },
            text = { Text("آیا مطمئن هستید که این کارت و تمام ${images.size} عکس آن حذف شوند؟") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        showDeleteCardDialog = false
                        onDeleteCard()
                    }
                ) {
                    Text("حذف")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteCardDialog = false }) { Text("لغو") }
            }
        )
    }

    if (showDeleteImageDialog && currentImage != null) {
        AlertDialog(
            onDismissRequest = { showDeleteImageDialog = false },
            title = { Text("حذف این عکس") },
            text = {
                Text(
                    if (images.size == 1) {
                        "این آخرین عکس کارت است؛ با حذف آن کل کارت حذف می‌شود."
                    } else {
                        "عکس شماره ${safeCurrentIndex + 1} از این کارت حذف شود؟"
                    }
                )
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        showDeleteImageDialog = false
                        onDeleteImage(currentImage)
                    }
                ) {
                    Text("حذف")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteImageDialog = false }) { Text("لغو") }
            }
        )
    }

    if (showNoteDialog) {
        var noteText by remember(card.id, card.note) { mutableStateOf(card.note) }
        AlertDialog(
            onDismissRequest = { showNoteDialog = false },
            title = { Text("یادداشت کارت #${card.number}") },
            text = {
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    placeholder = { Text("مثلاً: حق تقدم با ترامواست...") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveNote(noteText)
                        showNoteDialog = false
                    }
                ) {
                    Text("ذخیره")
                }
            },
            dismissButton = {
                TextButton(onClick = { showNoteDialog = false }) { Text("لغو") }
            }
        )
    }

    if (showMoveImageDialog && currentImage != null) {
        CardPickerDialog(
            title = "انتقال عکس ${safeCurrentIndex + 1} به کدام کارت؟",
            cards = otherCards,
            onDismiss = { showMoveImageDialog = false },
            onPick = { target ->
                showMoveImageDialog = false
                onMoveImageToCard(currentImage.id, target.id)
            }
        )
    }

    if (showMergeDialog) {
        CardPickerDialog(
            title = "ادغام کارت #${card.number} با کدام کارت؟",
            cards = otherCards,
            onDismiss = { showMergeDialog = false },
            onPick = { target ->
                showMergeDialog = false
                onMergeIntoCard(target.id)
            }
        )
    }
}

@Composable
private fun CardPickerDialog(
    title: String,
    cards: List<QuestionCard>,
    onDismiss: () -> Unit,
    onPick: (QuestionCard) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleMedium) },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(cards, key = { it.id }) { target ->
                    val thumb = rememberLocalImageBitmap(target.images.firstOrNull()?.filePath, maxSizePx = 160)
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPick(target) }
                    ) {
                        Row(
                            modifier = Modifier.padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = 40.dp, height = 50.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                            ) {
                                if (thumb != null) {
                                    Image(
                                        bitmap = thumb,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "کارت #${target.number}",
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${target.images.size} عکس · ${target.folder.label} · ${formatCardDateTime(target.lastImageTime)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = target.folder.color()
                                )
                                if (target.note.isNotBlank()) {
                                    Text(
                                        text = target.note,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("لغو") }
        }
    )
}

@Composable
private fun ZoomableScreenshot(filePath: String) {
    val bitmap = rememberLocalImageBitmap(filePath = filePath, maxSizePx = 1920)
    var scale by remember(filePath) { mutableFloatStateOf(1f) }
    var offset by remember(filePath) { mutableStateOf(Offset.Zero) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(filePath) {
                detectTapGestures(
                    onDoubleTap = {
                        if (scale > 1.05f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.4f
                        }
                    }
                )
            }
            .pointerInput(filePath) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pointerCount = event.changes.count { it.pressed }
                        if (pointerCount >= 2 || scale > 1.01f) {
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val newScale = (scale * zoomChange).coerceIn(1f, 4f)
                            if (newScale != scale || scale > 1.01f) {
                                scale = newScale
                                if (newScale <= 1.01f) {
                                    offset = Offset.Zero
                                } else {
                                    val maxX = size.width * (newScale - 1f) / 2f
                                    val maxY = size.height * (newScale - 1f) / 2f
                                    offset = Offset(
                                        x = (offset.x + panChange.x).coerceIn(-maxX, maxX),
                                        y = (offset.y + panChange.y).coerceIn(-maxY, maxY)
                                    )
                                }
                                event.changes.forEach { it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = "اسکرین‌شات سوال",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y
                    )
            )
        } else {
            Text(
                text = "در حال بارگذاری...",
                color = Color.White.copy(alpha = 0.7f),
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}
