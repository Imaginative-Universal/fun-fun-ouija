# Watchdog for Gradle on this machine: something (a game-booster utility; the emulator reads as a game)
# suspends every thread of the Gradle client and daemon JVMs partway through a build, which looks like a
# Gradle hang (no CPU, jstack cannot attach). This loop resumes any suspended java/kotlin process every
# two seconds. Run it in the background while building:
#   pwsh -File tools/gradle/unsuspend.ps1 -Seconds 900
param([int]$Seconds = 900)

Add-Type -TypeDefinition @'
using System; using System.Runtime.InteropServices;
public static class NtProc {
  [DllImport("ntdll.dll")] public static extern int NtResumeProcess(IntPtr h);
  [DllImport("kernel32.dll")] public static extern IntPtr OpenProcess(uint a, bool b, int pid);
  [DllImport("kernel32.dll")] public static extern bool CloseHandle(IntPtr h);
  public static int Resume(int pid) { var h = OpenProcess(0x0800, false, pid); if (h == IntPtr.Zero) return -1; var r = NtResumeProcess(h); CloseHandle(h); return r; }
}
'@

$end = (Get-Date).AddSeconds($Seconds)
while ((Get-Date) -lt $end) {
    foreach ($p in Get-Process -Name java, kotlin*, aapt2 -ErrorAction SilentlyContinue) {
        try {
            $threads = $p.Threads
            if ($threads.Count -gt 0) {
                $susp = ($threads | Where-Object { $_.WaitReason -eq 'Suspended' }).Count
                if ($susp -ge [Math]::Max(1, $threads.Count - 3)) {
                    $r = [NtProc]::Resume($p.Id)
                    "{0} resumed {1} ({2}): {3} of {4} threads were suspended" -f (Get-Date -Format HH:mm:ss), $p.ProcessName, $p.Id, $susp, $threads.Count
                }
            }
        } catch {}
    }
    Start-Sleep -Seconds 2
}
