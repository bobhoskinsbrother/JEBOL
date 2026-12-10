package org.jebol.adapter.host;

import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.jebol.adapter.host.ColourBarsInH264.HEIGHT;
import static org.jebol.adapter.host.ColourBarsInH264.RATE;
import static org.jebol.adapter.host.ColourBarsInH264.WIDTH;

record OnvifAnswers(String device, String address, int port) {

    private static final Pattern OPERATION = Pattern.compile("<(?:\\w+:)?Body[^>]*>\\s*<(?:\\w+:)?(\\w+)");

    private static final String VIDEO_SOURCE_CONFIGURATION = """
            <tt:VideoSourceConfiguration token="video_source"><tt:Name>video</tt:Name><tt:UseCount>1</tt:UseCount>
            <tt:SourceToken>video</tt:SourceToken><tt:Bounds x="0" y="0" width="%d" height="%d"/>
            </tt:VideoSourceConfiguration>""".formatted(WIDTH, HEIGHT);

    static String readOperation(String body) {
        Matcher found = OPERATION.matcher(body);
        return found.find() ? found.group(1) : "(none)";
    }

    int rtspPort() {
        return port + 1;
    }

    String streamAddress() {
        return "rtsp://" + address + ":" + rtspPort() + "/main";
    }

    String probeMatch(String relatesTo) {
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <s:Envelope xmlns:s="http://www.w3.org/2003/05/soap-envelope"
                 xmlns:a="http://schemas.xmlsoap.org/ws/2004/08/addressing"
                 xmlns:d="http://schemas.xmlsoap.org/ws/2005/04/discovery"
                 xmlns:dn="http://www.onvif.org/ver10/network/wsdl">
                <s:Header>
                <a:MessageID>urn:uuid:%s</a:MessageID>
                <a:RelatesTo>%s</a:RelatesTo>
                <a:To>http://schemas.xmlsoap.org/ws/2004/08/addressing/role/anonymous</a:To>
                <a:Action>http://schemas.xmlsoap.org/ws/2005/04/discovery/ProbeMatches</a:Action>
                <d:AppSequence InstanceId="1" MessageNumber="1"/>
                </s:Header>
                <s:Body>
                <d:ProbeMatches>
                <d:ProbeMatch>
                <a:EndpointReference><a:Address>%s</a:Address></a:EndpointReference>
                <d:Types>dn:NetworkVideoTransmitter</d:Types>
                <d:Scopes>%s</d:Scopes>
                <d:XAddrs>%s</d:XAddrs>
                <d:MetadataVersion>1</d:MetadataVersion>
                </d:ProbeMatch>
                </d:ProbeMatches>
                </s:Body>
                </s:Envelope>
                """.formatted(UUID.randomUUID(), relatesTo, device, String.join(" ", scopes()),
                serviceAddress("device_service"));
    }

    String envelope(String body) {
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <s:Envelope xmlns:s="http://www.w3.org/2003/05/soap-envelope"
                 xmlns:tds="http://www.onvif.org/ver10/device/wsdl"
                 xmlns:trt="http://www.onvif.org/ver10/media/wsdl"
                 xmlns:tt="http://www.onvif.org/ver10/schema">
                <s:Body>%s</s:Body>
                </s:Envelope>
                """.formatted(body);
    }

    Optional<String> answer(String operation) {
        return Optional.ofNullable(switch (operation) {
            case "GetServiceCapabilities" -> """
                    <tds:GetServiceCapabilitiesResponse><tds:Capabilities>
                    <tds:Network IPFilter="false" ZeroConfiguration="false" IPVersion6="false" DynDNS="false"/>
                    <tds:Security TLS1.0="false" TLS1.1="false" TLS1.2="false" UsernameToken="false" HttpDigest="false"/>
                    <tds:System DiscoveryResolve="false" DiscoveryBye="true" RemoteDiscovery="false" SystemBackup="false" SystemLogging="false" FirmwareUpgrade="false"/>
                    </tds:Capabilities></tds:GetServiceCapabilitiesResponse>""";
            case "GetSystemDateAndTime" -> systemDateAndTime(ZonedDateTime.now(ZoneOffset.UTC));
            case "GetDeviceInformation" -> """
                    <tds:GetDeviceInformationResponse><tds:Manufacturer>JEBOL</tds:Manufacturer>
                    <tds:Model>Test camera</tds:Model><tds:FirmwareVersion>1</tds:FirmwareVersion>
                    <tds:SerialNumber>1</tds:SerialNumber><tds:HardwareId>jebol</tds:HardwareId>
                    </tds:GetDeviceInformationResponse>""";
            case "GetHostname" -> """
                    <tds:GetHostnameResponse><tds:HostnameInformation><tt:FromDHCP>false</tt:FromDHCP>
                    <tt:Name>jebol-test-camera</tt:Name></tds:HostnameInformation></tds:GetHostnameResponse>""";
            case "GetServices" -> """
                    <tds:GetServicesResponse>
                    <tds:Service><tds:Namespace>http://www.onvif.org/ver10/device/wsdl</tds:Namespace>
                    <tds:XAddr>%s</tds:XAddr>
                    <tds:Version><tt:Major>2</tt:Major><tt:Minor>5</tt:Minor></tds:Version></tds:Service>
                    <tds:Service><tds:Namespace>http://www.onvif.org/ver10/media/wsdl</tds:Namespace>
                    <tds:XAddr>%s</tds:XAddr>
                    <tds:Version><tt:Major>2</tt:Major><tt:Minor>5</tt:Minor></tds:Version></tds:Service>
                    </tds:GetServicesResponse>""".formatted(serviceAddress("device_service"),
                    serviceAddress("media_service"));
            case "GetCapabilities" -> """
                    <tds:GetCapabilitiesResponse><tds:Capabilities>
                    <tt:Device><tt:XAddr>%s</tt:XAddr></tt:Device>
                    <tt:Media><tt:XAddr>%s</tt:XAddr>
                    <tt:StreamingCapabilities><tt:RTPMulticast>false</tt:RTPMulticast><tt:RTP_TCP>false</tt:RTP_TCP>
                    <tt:RTP_RTSP_TCP>false</tt:RTP_RTSP_TCP></tt:StreamingCapabilities></tt:Media>
                    </tds:Capabilities></tds:GetCapabilitiesResponse>""".formatted(serviceAddress("device_service"),
                    serviceAddress("media_service"));
            case "GetScopes" -> scopeList();
            case "GetNetworkProtocols" -> """
                    <tds:GetNetworkProtocolsResponse>
                    <tds:NetworkProtocols><tt:Name>HTTP</tt:Name><tt:Enabled>true</tt:Enabled><tt:Port>%d</tt:Port></tds:NetworkProtocols>
                    <tds:NetworkProtocols><tt:Name>RTSP</tt:Name><tt:Enabled>true</tt:Enabled><tt:Port>%d</tt:Port></tds:NetworkProtocols>
                    </tds:GetNetworkProtocolsResponse>""".formatted(port, rtspPort());
            case "GetProfiles" -> "<trt:GetProfilesResponse>" + profile("trt:Profiles") + "</trt:GetProfilesResponse>";
            case "GetProfile" -> "<trt:GetProfileResponse>" + profile("trt:Profile") + "</trt:GetProfileResponse>";
            case "GetVideoSourceConfigurations" -> "<trt:GetVideoSourceConfigurationsResponse>"
                    + sourceConfiguration("trt:Configurations") + "</trt:GetVideoSourceConfigurationsResponse>";
            case "GetVideoSourceConfiguration" -> "<trt:GetVideoSourceConfigurationResponse>"
                    + sourceConfiguration("trt:Configuration") + "</trt:GetVideoSourceConfigurationResponse>";
            case "GetCompatibleVideoSourceConfigurations" -> "<trt:GetCompatibleVideoSourceConfigurationsResponse>"
                    + sourceConfiguration("trt:Configurations") + "</trt:GetCompatibleVideoSourceConfigurationsResponse>";
            case "GetVideoEncoderConfigurations" -> "<trt:GetVideoEncoderConfigurationsResponse>"
                    + encoderConfiguration("trt:Configurations") + "</trt:GetVideoEncoderConfigurationsResponse>";
            case "GetVideoEncoderConfiguration" -> "<trt:GetVideoEncoderConfigurationResponse>"
                    + encoderConfiguration("trt:Configuration") + "</trt:GetVideoEncoderConfigurationResponse>";
            case "GetCompatibleVideoEncoderConfigurations" -> "<trt:GetCompatibleVideoEncoderConfigurationsResponse>"
                    + encoderConfiguration("trt:Configurations") + "</trt:GetCompatibleVideoEncoderConfigurationsResponse>";
            case "SetVideoEncoderConfiguration" -> "<trt:SetVideoEncoderConfigurationResponse/>";
            case "GetVideoSources" -> """
                    <trt:GetVideoSourcesResponse><trt:VideoSources token="video">
                    <tt:Framerate>%d</tt:Framerate><tt:Resolution><tt:Width>%d</tt:Width><tt:Height>%d</tt:Height></tt:Resolution>
                    </trt:VideoSources></trt:GetVideoSourcesResponse>""".formatted(RATE, WIDTH, HEIGHT);
            case "GetVideoEncoderConfigurationOptions" -> """
                    <trt:GetVideoEncoderConfigurationOptionsResponse><trt:Options>
                    <tt:QualityRange><tt:Min>1</tt:Min><tt:Max>5</tt:Max></tt:QualityRange>
                    <tt:H264><tt:ResolutionsAvailable><tt:Width>%d</tt:Width><tt:Height>%d</tt:Height></tt:ResolutionsAvailable>
                    <tt:GovLengthRange><tt:Min>1</tt:Min><tt:Max>1</tt:Max></tt:GovLengthRange>
                    <tt:FrameRateRange><tt:Min>1</tt:Min><tt:Max>%d</tt:Max></tt:FrameRateRange>
                    <tt:EncodingIntervalRange><tt:Min>1</tt:Min><tt:Max>1</tt:Max></tt:EncodingIntervalRange>
                    <tt:H264ProfilesSupported>Baseline</tt:H264ProfilesSupported></tt:H264>
                    </trt:Options></trt:GetVideoEncoderConfigurationOptionsResponse>""".formatted(WIDTH, HEIGHT, RATE);
            case "GetStreamUri" -> """
                    <trt:GetStreamUriResponse><trt:MediaUri><tt:Uri>%s</tt:Uri>
                    <tt:InvalidAfterConnect>false</tt:InvalidAfterConnect><tt:InvalidAfterReboot>false</tt:InvalidAfterReboot>
                    <tt:Timeout>PT0S</tt:Timeout></trt:MediaUri></trt:GetStreamUriResponse>""".formatted(streamAddress());
            default -> null;
        });
    }

    String sessionDescription() {
        Base64.Encoder base64 = Base64.getEncoder();
        return "v=0\r\no=- 0 0 IN IP4 " + address + "\r\ns=JEBOL test camera\r\nc=IN IP4 0.0.0.0\r\nt=0 0\r\n"
                + "m=video 0 RTP/AVP 96\r\na=control:" + streamAddress() + "/trackID=0\r\n"
                + "a=rtpmap:96 H264/90000\r\na=fmtp:96 packetization-mode=1; sprop-parameter-sets="
                + base64.encodeToString(ColourBarsInH264.SEQUENCE_PARAMETERS) + ","
                + base64.encodeToString(ColourBarsInH264.PICTURE_PARAMETERS)
                + "; profile-level-id=42C01E\r\na=framerate:" + RATE + "\r\na=x-dimensions:" + WIDTH + "," + HEIGHT
                + "\r\n";
    }

    private String serviceAddress(String service) {
        return "http://" + address + ":" + port + "/onvif/" + service;
    }

    private static String[] scopes() {
        return new String[] {"onvif://www.onvif.org/type/video_encoder", "onvif://www.onvif.org/Profile/Streaming",
                "onvif://www.onvif.org/name/JEBOL%20test%20camera", "onvif://www.onvif.org/hardware/jebol"};
    }

    private static String scopeList() {
        StringBuilder list = new StringBuilder("<tds:GetScopesResponse>");
        for (String scope : scopes()) {
            list.append("<tds:Scopes><tt:ScopeDef>Fixed</tt:ScopeDef><tt:ScopeItem>").append(scope)
                    .append("</tt:ScopeItem></tds:Scopes>");
        }
        return list.append("</tds:GetScopesResponse>").toString();
    }

    private static String systemDateAndTime(ZonedDateTime now) {
        return """
                <tds:GetSystemDateAndTimeResponse><tds:SystemDateAndTime>
                <tt:DateTimeType>NTP</tt:DateTimeType><tt:DaylightSavings>false</tt:DaylightSavings>
                <tt:TimeZone><tt:TZ>UTC0</tt:TZ></tt:TimeZone>
                <tt:UTCDateTime><tt:Time><tt:Hour>%d</tt:Hour><tt:Minute>%d</tt:Minute><tt:Second>%d</tt:Second></tt:Time>
                <tt:Date><tt:Year>%d</tt:Year><tt:Month>%d</tt:Month><tt:Day>%d</tt:Day></tt:Date></tt:UTCDateTime>
                </tds:SystemDateAndTime></tds:GetSystemDateAndTimeResponse>""".formatted(now.getHour(),
                now.getMinute(), now.getSecond(), now.getYear(), now.getMonthValue(), now.getDayOfMonth());
    }

    private static String profile(String element) {
        return "<" + element + " token=\"main\" fixed=\"true\"><tt:Name>main</tt:Name>" + VIDEO_SOURCE_CONFIGURATION
                + encoderConfiguration("tt:VideoEncoderConfiguration") + "</" + element + ">";
    }

    private static String sourceConfiguration(String element) {
        return VIDEO_SOURCE_CONFIGURATION.replace("tt:VideoSourceConfiguration", element);
    }

    private static String encoderConfiguration(String element) {
        return """
                <%1$s token="video_encoder"><tt:Name>H264</tt:Name><tt:UseCount>1</tt:UseCount>
                <tt:Encoding>H264</tt:Encoding>
                <tt:Resolution><tt:Width>%2$d</tt:Width><tt:Height>%3$d</tt:Height></tt:Resolution>
                <tt:Quality>5</tt:Quality>
                <tt:RateControl><tt:FrameRateLimit>%4$d</tt:FrameRateLimit><tt:EncodingInterval>1</tt:EncodingInterval>
                <tt:BitrateLimit>20000</tt:BitrateLimit></tt:RateControl>
                <tt:H264><tt:GovLength>1</tt:GovLength><tt:H264Profile>Baseline</tt:H264Profile></tt:H264>
                <tt:Multicast><tt:Address><tt:Type>IPv4</tt:Type><tt:IPv4Address>0.0.0.0</tt:IPv4Address></tt:Address>
                <tt:Port>0</tt:Port><tt:TTL>1</tt:TTL><tt:AutoStart>false</tt:AutoStart></tt:Multicast>
                <tt:SessionTimeout>PT60S</tt:SessionTimeout>
                </%1$s>""".formatted(element, WIDTH, HEIGHT, RATE);
    }
}
