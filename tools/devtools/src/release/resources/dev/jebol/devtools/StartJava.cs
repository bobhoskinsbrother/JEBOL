using System;
using System.Diagnostics;
using System.IO;
using System.Reflection;
using System.Runtime.InteropServices;
using Microsoft.Win32;

[assembly: AssemblyTitle(@"${summary}")]
[assembly: AssemblyProduct(@"${title}")]
[assembly: AssemblyCompany(@"${publisher}")]
[assembly: AssemblyVersion("${version}")]

static class StartJava
{
    const string JavaVersion = "${java}";
    const int NoJava = 1;

    static int Main()
    {
        string java = LocateTemurin() ?? LocateJavaHome();
        if (java == null)
        {
            Console.Error.WriteLine("${command} needs Java " + JavaVersion + ", which is not on this computer. To install it:");
            Console.Error.WriteLine("  winget install ${needed}");
            return NoJava;
        }
        ProcessStartInfo start = new ProcessStartInfo(java, FormArguments());
        start.UseShellExecute = false;
        Console.CancelKeyPress += LeaveToJava;
        using (Process process = Process.Start(start))
        {
            EndsWithThisProgram.Add(process);
            process.WaitForExit();
            return process.ExitCode;
        }
    }

    static void LeaveToJava(object sender, ConsoleCancelEventArgs pressed)
    {
        pressed.Cancel = true;
    }

    static string FormArguments()
    {
        string jars = Path.Combine(AppDomain.CurrentDomain.BaseDirectory, "app", "*");
        return @"${options} -cp " + "\"" + jars + "\"" + @" ${mainClass}" + ReadTypedWords(Environment.CommandLine);
    }

    static string ReadTypedWords(string line)
    {
        bool isQuoted = false;
        for (int at = 0; at < line.Length; at++)
        {
            if (line[at] == '"')
            {
                isQuoted = !isQuoted;
            }
            else if (!isQuoted && char.IsWhiteSpace(line[at]))
            {
                return line.Substring(at);
            }
        }
        return "";
    }

    static string LocateTemurin()
    {
        string newest = null;
        Version newestVersion = null;
        using (RegistryKey machine = RegistryKey.OpenBaseKey(RegistryHive.LocalMachine, RegistryView.Registry64))
        using (RegistryKey installed = machine.OpenSubKey(@"SOFTWARE\Eclipse Adoptium\JDK"))
        {
            foreach (string name in installed == null ? new string[0] : installed.GetSubKeyNames())
            {
                Version version;
                if (!Version.TryParse(name, out version) || version.Major.ToString() != JavaVersion || version < newestVersion)
                {
                    continue;
                }
                using (RegistryKey where = installed.OpenSubKey(name + @"\hotspot\MSI"))
                {
                    string java = where == null ? null : LocateJavaIn(where.GetValue("Path") as string);
                    if (java != null)
                    {
                        newest = java;
                        newestVersion = version;
                    }
                }
            }
        }
        return newest;
    }

    static string LocateJavaHome()
    {
        string home = Environment.GetEnvironmentVariable("JAVA_HOME");
        string java = LocateJavaIn(home);
        if (java == null || !File.Exists(Path.Combine(home, "release")))
        {
            return null;
        }
        foreach (string line in File.ReadAllLines(Path.Combine(home, "release")))
        {
            if (line.StartsWith("JAVA_VERSION=") && line.Substring(13).Trim('"').Split('.', '-', '+')[0] == JavaVersion)
            {
                return java;
            }
        }
        return null;
    }

    static string LocateJavaIn(string home)
    {
        if (string.IsNullOrEmpty(home))
        {
            return null;
        }
        string java = Path.Combine(home, "bin", "java.exe");
        return File.Exists(java) ? java : null;
    }
}

static class EndsWithThisProgram
{
    const int ExtendedLimits = 9;
    const uint EndedWithItsLastHandle = 0x2000;
    const uint WhatItStartsIsNotInIt = 0x1000;

    public static void Add(Process process)
    {
        IntPtr job = CreateJobObject(IntPtr.Zero, null);
        Limits limits = new Limits();
        limits.Flags = EndedWithItsLastHandle | WhatItStartsIsNotInIt;
        SetInformationJobObject(job, ExtendedLimits, ref limits, Marshal.SizeOf(limits));
        AssignProcessToJobObject(job, process.Handle);
    }

    [StructLayout(LayoutKind.Sequential)]
    struct Limits
    {
        public long ProcessTime, JobTime;
        public uint Flags;
        public UIntPtr SmallestWorkingSet, LargestWorkingSet;
        public uint Processes;
        public UIntPtr Affinity;
        public uint Priority, Scheduling;
        public ulong Reads, Writes, Others, ReadBytes, WrittenBytes, OtherBytes;
        public UIntPtr ProcessMemory, JobMemory, PeakProcessMemory, PeakJobMemory;
    }

    [DllImport("kernel32.dll", CharSet = CharSet.Unicode)]
    static extern IntPtr CreateJobObject(IntPtr security, string name);

    [DllImport("kernel32.dll")]
    static extern bool SetInformationJobObject(IntPtr job, int kind, ref Limits limits, int size);

    [DllImport("kernel32.dll")]
    static extern bool AssignProcessToJobObject(IntPtr job, IntPtr process);
}
