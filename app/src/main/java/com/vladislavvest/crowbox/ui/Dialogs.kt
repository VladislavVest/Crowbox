package com.vladislavvest.crowbox.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties

/**
 * Обычное окно Material, но ширину задаём сами. Со стандартной шириной Android за один проход
 * меряет окно дважды, на узкой и на широкой ширине. С крупным шрифтом строки в них ложатся
 * по-разному, прокрутка и поля ввода каждый раз «меняются», и окно пересчитывается без конца.
 */
@Composable
fun AlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    shape: Shape = AlertDialogDefaults.shape,
    containerColor: Color = AlertDialogDefaults.containerColor,
) = androidx.compose.material3.AlertDialog(
    onDismissRequest = onDismissRequest,
    confirmButton = confirmButton,
    modifier = Modifier.padding(horizontal = 16.dp).then(modifier),
    dismissButton = dismissButton,
    title = title,
    text = text,
    shape = shape,
    containerColor = containerColor,
    properties = DialogProperties(usePlatformDefaultWidth = false),
)
