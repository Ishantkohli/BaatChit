package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.QrCode
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.local.ContactEntity
import com.example.data.local.LocalIdentityEntity
import com.example.media.QrCodeHelper
import com.example.security.CryptoEngine
import com.example.ui.components.DigiChatTopBar
import com.example.ui.components.GlassCard
import com.example.ui.components.PeerAvatar
import com.example.ui.components.SecurityBadgePill
import com.example.ui.theme.LocalDigiChatColors
import java.util.concurrent.Executors

@Composable
fun AddContactScreen(
    myInviteLink: String?,
    myUserId: String,
    feedback: String?,
    onBack: () -> Unit,
    onOpenQrScanner: () -> Unit,
    onAddById: (String, String) -> Unit,
    onAddByInvite: (String) -> Unit,
    onClearFeedback: () -> Unit
) {
    val context = LocalContext.current
    var peerId by remember { mutableStateOf("") }
    var alias by remember { mutableStateOf("") }
    var inviteInput by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        DigiChatTopBar(title = "Add Contact", subtitle = "No phone number required", onBack = onBack)

        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            GlassCard {
                Text("Add by DigiChat ID", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = peerId,
                    onValueChange = { peerId = it.uppercase(); onClearFeedback() },
                    label = { Text("DigiChat ID") },
                    placeholder = { Text("DG-XXXX-XXXX-XXXX-XXXX") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("add_contact_id_input")
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = alias,
                    onValueChange = { alias = it },
                    label = { Text("Nickname (local only)") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = { onAddById(peerId, alias) },
                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("add_contact_submit"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.PersonAdd, null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Add Contact")
                }
            }

            GlassCard {
                Text("Paste invitation link", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(4.dp))
                Text("Invitation links include the peer's EC P-256 public key for immediate fingerprint verification.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = inviteInput,
                    onValueChange = { inviteInput = it; onClearFeedback() },
                    placeholder = { Text("digichat://invite?id=...") },
                    maxLines = 3,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { onAddByInvite(inviteInput) },
                        modifier = Modifier.weight(1f).height(48.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) { Text("Import Link") }
                    OutlinedButton(
                        onClick = onOpenQrScanner,
                        modifier = Modifier.weight(1f).height(48.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.QrCodeScanner, null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Scan QR")
                    }
                }
            }

            if (feedback != null) {
                GlassCard(borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)) {
                    Text(feedback, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                }
            }

            GlassCard {
                Text("Share your private invite", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(6.dp))
                Text(myUserId, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("DigiChat ID", myUserId))
                        },
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Copy ID")
                    }
                    Button(
                        onClick = {
                            val link = myInviteLink ?: return@Button
                            val share = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, link)
                            }
                            context.startActivity(Intent.createChooser(share, "Share DigiChat invite"))
                        },
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Rounded.Share, null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share Link")
                    }
                }
            }
        }
    }
}

@Composable
fun QrScannerScreen(
    myInviteLink: String?,
    myUserId: String,
    myFingerprint: String,
    onBack: () -> Unit,
    onScannedInvite: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var mode by remember { mutableIntStateOf(0) } // 0 = My QR, 1 = Scan Camera
    var hasCameraPerm by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var lastScanned by remember { mutableStateOf<String?>(null) }

    val camLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasCameraPerm = granted
    }

    val qrBitmap: Bitmap? = remember(myInviteLink) {
        myInviteLink?.let { QrCodeHelper.generateQrBitmap(it, 600) }
    }

    LaunchedEffect(mode) {
        if (mode == 1 && !hasCameraPerm) {
            camLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        DigiChatTopBar(title = "QR Verification", subtitle = "Pair & verify identity keys", onBack = onBack)

        Column(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = mode == 0,
                    onClick = { mode = 0 },
                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                    icon = { Icon(Icons.Rounded.QrCode, null, modifier = Modifier.size(18.dp)) }
                ) { Text("My QR") }
                SegmentedButton(
                    selected = mode == 1,
                    onClick = { mode = 1 },
                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                    icon = { Icon(Icons.Rounded.QrCodeScanner, null, modifier = Modifier.size(18.dp)) }
                ) { Text("Scan Peer") }
            }

            Spacer(modifier = Modifier.height(24.dp))

            if (mode == 0) {
                GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                        if (qrBitmap != null) {
                            Box(
                                modifier = Modifier
                                    .size(240.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(Color.White)
                                    .padding(12.dp)
                            ) {
                                Image(
                                    bitmap = qrBitmap.asImageBitmap(),
                                    contentDescription = "My DigiChat QR invitation code",
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(myUserId, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text("Key Fingerprint", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(myFingerprint, style = MaterialTheme.typography.labelSmall)
                    }
                }
            } else {
                if (!hasCameraPerm) {
                    GlassCard {
                        Text("Camera permission is needed strictly to scan peer QR codes.", style = MaterialTheme.typography.bodyMedium)
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(onClick = { camLauncher.launch(Manifest.permission.CAMERA) }) { Text("Grant Camera Permission") }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(340.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .border(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f), RoundedCornerShape(24.dp))
                    ) {
                        AndroidView(
                            factory = { ctx ->
                                val previewView = PreviewView(ctx)
                                val executor = Executors.newSingleThreadExecutor()
                                val future = ProcessCameraProvider.getInstance(ctx)
                                future.addListener({
                                    val provider = future.get()
                                    val preview = Preview.Builder().build().also {
                                        it.surfaceProvider = previewView.surfaceProvider
                                    }
                                    val analysis = ImageAnalysis.Builder()
                                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                        .build()
                                    analysis.setAnalyzer(executor) { image ->
                                        val plane = image.planes.firstOrNull()
                                        if (plane != null) {
                                            val buf = plane.buffer
                                            val data = ByteArray(buf.remaining())
                                            buf.get(data)
                                            val decoded = QrCodeHelper.decodeYuvFrame(data, image.width, image.height)
                                            if (decoded != null && decoded != lastScanned) {
                                                lastScanned = decoded
                                                previewView.post { onScannedInvite(decoded) }
                                            }
                                        }
                                        image.close()
                                    }
                                    runCatching {
                                        provider.unbindAll()
                                        provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                                    }
                                }, ContextCompat.getMainExecutor(ctx))
                                previewView
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    Text("Point at a peer's DigiChat QR code to import and verify their identity key.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
fun UserProfileScreen(
    selfIdentity: LocalIdentityEntity?,
    peerContact: ContactEntity?,
    onBack: () -> Unit,
    onUpdateSelfName: (String) -> Unit,
    onToggleVerifyPeer: () -> Unit,
    onToggleBlockPeer: () -> Unit
) {
    val context = LocalContext.current
    val ext = LocalDigiChatColors.current
    val isSelf = peerContact == null
    var editName by remember(selfIdentity?.displayName) { mutableStateOf(selfIdentity?.displayName ?: "") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        DigiChatTopBar(title = if (isSelf) "My Profile" else "Peer Profile", onBack = onBack)

        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val name = if (isSelf) selfIdentity?.displayName ?: "DigiChat User" else peerContact.displayName
            val userId = if (isSelf) selfIdentity?.userId ?: "" else peerContact.peerId
            val fingerprint = if (isSelf) selfIdentity?.keyFingerprint ?: "" else peerContact.keyFingerprint

            PeerAvatar(name = name, size = 88.dp, isOnline = peerContact?.isOnline == true, isVerified = peerContact?.isVerified == true)
            Text(name, style = MaterialTheme.typography.headlineMedium)
            SecurityBadgePill(
                label = if (isSelf) "LOCAL IDENTITY KEY" else if (peerContact.isVerified) "VERIFIED PEER" else "UNVERIFIED",
                icon = Icons.Rounded.VerifiedUser,
                tint = if (isSelf || peerContact.isVerified) ext.verified else ext.warning
            )

            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text("DigiChat ID", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(userId, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("DigiChat ID", userId))
                    }) { Text("Copy") }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text("Key Fingerprint (SHA-256)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(fingerprint, style = MaterialTheme.typography.labelSmall)
            }

            if (isSelf) {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Edit display name", style = MaterialTheme.typography.titleSmall)
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(value = editName, onValueChange = { if (it.length <= 48) editName = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(onClick = { onUpdateSelfName(editName) }, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                        Text("Save locally")
                    }
                }
            } else {
                val safety = if (selfIdentity != null && peerContact.publicKeySpki.isNotBlank()) {
                    CryptoEngine.computeSafetyNumber(selfIdentity.publicKeySpki, peerContact.publicKeySpki)
                } else null

                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Safety Number", style = MaterialTheme.typography.titleSmall)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(safety ?: "Awaiting public key exchange", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = onToggleVerifyPeer, modifier = Modifier.weight(1f).height(48.dp)) {
                            Text(if (peerContact.isVerified) "Unverify" else "Verify Peer")
                        }
                        OutlinedButton(
                            onClick = onToggleBlockPeer,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = ext.danger),
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Icon(Icons.Rounded.Block, null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (peerContact.isBlocked) "Unblock" else "Block")
                        }
                    }
                }
            }
        }
    }
}
