// Nooir Hub isolated QA launcher. MIT; see accompanying project license.
// Windows .NET Framework desktop entry point; no shell, no PowerShell, no app rebuild.
using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Net.NetworkInformation;
using System.Security.Cryptography;
using System.Text;
using System.Text.RegularExpressions;
using System.Threading;
using System.Windows.Forms;
using Microsoft.Win32;

internal static class NooirLauncher {
    const string Title = "Nooir Hub — isolated test";
    const string Marker = "NOOIR_ISOLATED_BACKEND_QA_V1";
    static string Root = Path.GetFullPath(AppDomain.CurrentDomain.BaseDirectory).TrimEnd(Path.DirectorySeparatorChar);
    static bool Under(string path,string root) {
        return path.Equals(root,StringComparison.OrdinalIgnoreCase) ||
            path.StartsWith(root.TrimEnd('\\')+"\\",StringComparison.OrdinalIgnoreCase);
    }
    static bool Reparse(string path) {
        return (File.GetAttributes(path)&FileAttributes.ReparsePoint)!=0;
    }
    static string FindJava(string path) {
        try {
            if (String.IsNullOrWhiteSpace(path)) return null;
            path=path.Trim().Trim('"');
            if (!Path.IsPathRooted(path) || path.StartsWith(@"\\") || !Regex.IsMatch(path,@"^[A-Za-z]:\\")) return null;
            path=Path.GetFullPath(path);
            if (!Path.GetFileName(path).Equals("java.exe",StringComparison.OrdinalIgnoreCase))
                path=Path.Combine(path,"bin","java.exe");
            if (!File.Exists(path)) return null;
            // The separately shipped backend JDK is a sibling of the actual
            // app image, never a replacement for its embedded UI runtime.
            string bundled=Path.Combine(Root,"backend-runtime","bin","java.exe");
            if (Under(path,Root) && !path.Equals(bundled,StringComparison.OrdinalIgnoreCase)) return null;
            if (path.Equals(bundled,StringComparison.OrdinalIgnoreCase)) {
                for (var d=new DirectoryInfo(Path.GetDirectoryName(path));d!=null;d=d.Parent)
                    if ((d.Attributes&FileAttributes.ReparsePoint)!=0) return null;
                if(Reparse(path))return null;
            }
            // Require a real JDK distribution root and Java 21 version. Do not execute
            // an arbitrary PATH shim or a binary from the extracted test directory.
            string home=Directory.GetParent(Path.GetDirectoryName(path)).FullName;
            if (!File.Exists(Path.Combine(home,"release")) ||
                (!path.Equals(bundled,StringComparison.OrdinalIgnoreCase) &&
                 !File.Exists(Path.Combine(home,"bin","javac.exe")))) return null;
            string release=File.ReadAllText(Path.Combine(home,"release"));
            if (!Regex.IsMatch(release,"(?m)^JAVA_VERSION=\"21(?:[.\\-+][^\"]*)?\"\\r?$")) return null;
            var psi=new ProcessStartInfo(path,"-version"){UseShellExecute=false,CreateNoWindow=true,RedirectStandardOutput=true,RedirectStandardError=true,WorkingDirectory=home};
            // Do not allow inherited options to inject Java agents into a version check.
            foreach(string key in new[]{"JAVA_TOOL_OPTIONS","JDK_JAVA_OPTIONS","_JAVA_OPTIONS","CLASSPATH"}) psi.EnvironmentVariables.Remove(key);
            using(var p=Process.Start(psi)) {
                if(!p.WaitForExit(10000)){try{p.Kill();}catch{}return null;}
                string version=p.StandardError.ReadToEnd()+"\n"+p.StandardOutput.ReadToEnd();
                return p.ExitCode==0 && Regex.IsMatch(version,"version \"21(?:[.\\-+\"])",RegexOptions.IgnoreCase)?path:null;
            }
        } catch { return null; }
    }
    static IEnumerable<string> RegistryHomes() {
        var homes=new List<string>();
        foreach(var hive in new[]{RegistryHive.LocalMachine,RegistryHive.CurrentUser})
        foreach(var view in new[]{RegistryView.Registry64,RegistryView.Registry32})
        foreach(var key in new[]{@"SOFTWARE\JavaSoft\JDK",@"SOFTWARE\JavaSoft\Java Development Kit"}) {
            try {
                using(var b=RegistryKey.OpenBaseKey(hive,view))
                using(var k=b.OpenSubKey(key)) if(k!=null)
                foreach(var n in k.GetSubKeyNames()) using(var v=k.OpenSubKey(n)) {
                    if(v!=null) homes.Add(v.GetValue("JavaHome") as string);
                }
            } catch {}
        }
        return homes;
    }
    static IEnumerable<string> KnownHomes() {
        var homes=new List<string>();
        foreach(var parent in new[]{Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles),Environment.GetFolderPath(Environment.SpecialFolder.ProgramFilesX86)})
        foreach(var vendor in new[]{"Eclipse Adoptium","Java","Microsoft","Amazon Corretto","BellSoft","Zulu","Azul Systems","RedHat","OpenJDK"}) {
            try {
                string dir=Path.Combine(parent,vendor);
                if(Directory.Exists(dir)) homes.AddRange(Directory.GetDirectories(dir).OrderByDescending(x=>x,StringComparer.OrdinalIgnoreCase));
            }catch{}
        }
        return homes;
    }
    static string DetectJava() {
        var candidates=new List<string>();
        candidates.Add(Path.Combine(Root,"backend-runtime","bin","java.exe"));
        candidates.Add(Environment.GetEnvironmentVariable("JAVA_HOME"));
        candidates.AddRange(RegistryHomes());
        candidates.AddRange(KnownHomes());
        foreach(string dir in (Environment.GetEnvironmentVariable("PATH")??"").Split(';')) {
            try { if(Path.IsPathRooted(dir.Trim().Trim('"'))) candidates.Add(Path.Combine(dir.Trim().Trim('"'),"java.exe")); }catch{}
        }
        foreach(string c in candidates.Where(x=>!String.IsNullOrWhiteSpace(x)).Distinct(StringComparer.OrdinalIgnoreCase)){
            string java=FindJava(c);if(java!=null)return java;
        }
        return null;
    }
    static string ChooseJava() {
        while(true) {
            string detected=DetectJava(); if(detected!=null)return detected;
            var choice=MessageBox.Show("No compatible Java 21 JDK was found.\n\nYes: choose an installed Java 21 bin\\java.exe.\nNo: open the official Eclipse Temurin Java 21 download page, install Java, then launch Nooir Hub again.\nCancel: exit without changing your library.",Title,MessageBoxButtons.YesNoCancel,MessageBoxIcon.Information);
            if(choice==DialogResult.Cancel)return null;
            if(choice==DialogResult.No){
                Process.Start(new ProcessStartInfo("https://adoptium.net/temurin/releases/?version=21&os=windows&arch=x64&package=jdk"){UseShellExecute=true});
                return null;
            }
            using(var dialog=new OpenFileDialog()){dialog.Title="Select Java 21 JDK bin\\java.exe";dialog.Filter="Java executable (java.exe)|java.exe";dialog.CheckFileExists=true;
                if(dialog.ShowDialog()!=DialogResult.OK)return null;
                string picked=FindJava(dialog.FileName);if(picked!=null)return picked;
                MessageBox.Show("Please select java.exe from an installed Java 21 JDK, outside this package.",Title,MessageBoxButtons.OK,MessageBoxIcon.Warning);
            }
        }
    }
    static string PrepareRoot() {
        string data=Path.Combine(Root,"isolated-test-data");
        string normal=Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile),".mihonnooir");
        if(Under(data,normal)||Under(normal,data))throw new InvalidOperationException("Move this test package outside your existing library.");
        for(var d=new DirectoryInfo(Root);d!=null;d=d.Parent)
            if((d.Attributes&FileAttributes.ReparsePoint)!=0)throw new InvalidOperationException("Extract the test package to a regular local folder, not a junction or symbolic link.");
        string marker=Path.Combine(data,".nooir-isolated-backend-qa");
        if(!Directory.Exists(data)){
            Directory.CreateDirectory(data);
            using(var fs=new FileStream(marker,FileMode.CreateNew,FileAccess.Write,FileShare.None))
            using(var writer=new StreamWriter(fs,new UTF8Encoding(false))) writer.WriteLine(Marker);
        }
        if(Reparse(data)||!File.Exists(marker)||Reparse(marker)||new FileInfo(marker).Length>128||File.ReadAllText(marker).Trim()!=Marker)
            throw new InvalidOperationException("The existing test-data directory has no valid isolation marker. Do not use your normal library. Extract a fresh copy.");
        foreach(string item in Directory.EnumerateFileSystemEntries(data))
            if(Reparse(item))throw new InvalidOperationException("The test-data root contains a link or junction.");
        return data;
    }
    [STAThread] static int Main(string[] args) {
        Application.EnableVisualStyles();
        try {
            string exe=Path.Combine(Root,"Nooir-Hub-Windows-Isolated-QA","MihonNooir-Compose-Preview.exe");
            if(!File.Exists(exe))throw new FileNotFoundException("Extract the entire ZIP before opening Nooir Hub.",exe);
            string key;
            using(var sha=SHA256.Create())key=BitConverter.ToString(sha.ComputeHash(Encoding.UTF8.GetBytes(Root.ToUpperInvariant()))).Replace("-","");
            bool created;
            using(var mutex=new Mutex(true,@"Local\NooirHubQA-"+key,out created)){
                if(!created)throw new InvalidOperationException("This Nooir Hub test package is already running.");
                string java=ChooseJava();if(java==null)return 0;
                if(IPGlobalProperties.GetIPGlobalProperties().GetActiveTcpListeners().Any(x=>x.Port==4567))
                    throw new InvalidOperationException("Port 4567 is occupied. Close your existing Nooir Hub/MihonNooir or Suwayomi normally, then try again. No service will be stopped automatically.");
                string data=PrepareRoot();
                // Verify-only mode is used for automated launcher detection testing. It
                // does not start an app or change the backend trust policy.
                if(args.Length==1 && args[0]=="--verify-java-and-isolation"){
                    File.WriteAllText(Path.Combine(data,"launcher-detection.txt"),"PASS: detected Java 21 runtime and isolated data root\n"+java+"\n",new UTF8Encoding(false));return 0;
                }
                if(args.Length!=0)throw new InvalidOperationException("Unknown launcher argument.");
                var info=new ProcessStartInfo(exe){UseShellExecute=false,WorkingDirectory=Path.GetDirectoryName(exe)};
                foreach(string n in new[]{"JAVA_TOOL_OPTIONS","JDK_JAVA_OPTIONS","_JAVA_OPTIONS","CLASSPATH"})info.EnvironmentVariables.Remove(n);
                info.EnvironmentVariables["MIHONNOOIR_DATA_DIR"]=data;
                info.EnvironmentVariables["MIHONNOOIR_PATCHED_BACKEND_QA"]="1";
                info.EnvironmentVariables["NOOIR_QA_BACKEND_JAVA"]=java;
                using(var p=Process.Start(info)){p.WaitForExit();return p.ExitCode;}
            }
        }catch(Exception e){MessageBox.Show(e.Message,Title,MessageBoxButtons.OK,MessageBoxIcon.Error);return 1;}
    }
}
