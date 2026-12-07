package dev.nooir.desktop.compose

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.nooir.bridge.NooirDeviceProfile
import dev.nooir.bridge.NooirDeviceProfiles

internal fun validatedCustomReader(width:String,height:String):NooirDeviceProfile? =
    runCatching { NooirDeviceProfiles.forId(NooirDeviceProfiles.custom(width.toInt(),height.toInt())) }.getOrNull()

@Composable
internal fun ComposeDeviceChoice(device:NooirDeviceProfile,enabled:Boolean,change:(NooirDeviceProfile)->Unit) {
    var open by remember{mutableStateOf(false)}
    ExportChoice(device.name,NooirDeviceProfiles.builtins.map{it.name}+"Custom resolution…",enabled){name->
        if(name=="Custom resolution…")open=true else {
            val hardware=NooirDeviceProfiles.builtins.first{it.name==name}
            if(NooirDeviceProfiles.stockId(device.id)!=hardware.id)change(hardware)
        }
    }
    Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){Text(device.width.toString()+" × "+device.height+" px · Auto: "+device.autoFormat.name,style=MaterialTheme.typography.bodySmall);DesktopGuideLink(DesktopGuide.DEVICE,"Device guide ↗",enabled)}
    if(NooirDeviceProfiles.supportsFirmwareChoice(device.id)){
        DesktopHelpLabel("Reader firmware",DesktopGuide.FIRMWARE,"Firmware guide ↗",enabled)
        ExportChoice(if(NooirDeviceProfiles.isCrossPoint(device.id)) "CrossPoint" else "Stock",
            listOf("Stock","CrossPoint"),enabled){ firmware ->
            val id=if(firmware=="CrossPoint")NooirDeviceProfiles.crossPointId(device.id) else NooirDeviceProfiles.stockId(device.id)
            change(NooirDeviceProfiles.forId(id))
        }
        Text("Select CrossPoint only if already installed; this app does not flash firmware.",style=MaterialTheme.typography.bodySmall)
    }
    Text(NooirDeviceProfiles.transferHint(device.id),style=MaterialTheme.typography.bodySmall)
    if(device.note.isNotBlank())Text(device.note,style=MaterialTheme.typography.bodySmall)
    if(NooirDeviceProfiles.isCustom(device.id))Text("Custom output; verify format compatibility on your reader.",style=MaterialTheme.typography.bodySmall)
    if(open){
        var width by remember{mutableStateOf(device.width.toString())}
        var height by remember{mutableStateOf(device.height.toString())}
        val profile=validatedCustomReader(width,height)
        AlertDialog(onDismissRequest={open=false},title={Text("Custom reader resolution")},
            text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
                OutlinedTextField(width,{width=it.filter(Char::isDigit).take(4)},label={Text("Width (px)")},singleLine=true)
                OutlinedTextField(height,{height=it.filter(Char::isDigit).take(4)},label={Text("Height (px)")},singleLine=true)
                Text("64–4096 pixels per edge; maximum 3 million pixels.",style=MaterialTheme.typography.bodySmall)
                if(profile==null)Text("Enter a valid resolution.",color=MaterialTheme.colorScheme.error)
                Text("Custom size does not guarantee reader format or Wi-Fi compatibility.",style=MaterialTheme.typography.bodySmall)
            }},confirmButton={Button(enabled=profile!=null,onClick={profile?.let(change);open=false}){Text("Apply")}},
            dismissButton={TextButton(onClick={open=false}){Text("Cancel")}})
    }
}
