$null = [Windows.Devices.Enumeration.DeviceInformation, Windows.Devices.Enumeration, ContentType = WindowsRuntime]
$null = [Windows.Security.Credentials.PasswordCredential, Windows.Security.Credentials, ContentType = WindowsRuntime]
$assembly = [Windows.Devices.Enumeration.DeviceInformation].Assembly
$names = 'IDeviceInformationStatics2', 'IDeviceInformation2', 'IDeviceInformationPairing', 'IDeviceInformationPairing2',
    'IDeviceInformationCustomPairing', 'IDevicePairingRequestedEventArgs', 'IDevicePairingRequestedEventArgs2',
    'IDevicePairingResult', 'IDeviceUnpairingResult'
"Windows $([Environment]::OSVersion.Version)"
foreach ($name in $names) {
    $type = $assembly.GetType("Windows.Devices.Enumeration.$name")
    $slots = $type.GetMethods() | Sort-Object MetadataToken | ForEach-Object -Begin { $slot = 6 } -Process {
        '{0} {1}' -f $slot, $_.Name
        $slot++
    }
    '{0} {{{1}}}: {2}' -f $name, $type.GUID, ($slots -join ', ')
}
$credentials = [Windows.Security.Credentials.PasswordCredential].Assembly.GetType('Windows.Security.Credentials.IPasswordCredential')
'IPasswordCredential {{{0}}}' -f $credentials.GUID
foreach ($enum in 'DevicePairingKinds', 'DevicePairingResultStatus', 'DevicePairingProtectionLevel',
    'DeviceUnpairingResultStatus') {
    $type = $assembly.GetType("Windows.Devices.Enumeration.$enum")
    '{0}: {1}' -f $enum, (([Enum]::GetValues($type) | ForEach-Object { '{0}={1}' -f $_, [int]$_ }) -join ', ')
}
