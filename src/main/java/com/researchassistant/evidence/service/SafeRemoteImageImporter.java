package com.researchassistant.evidence.service;

import org.springframework.stereotype.Service;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.DnsResolver;
import org.apache.hc.core5.util.Timeout;
import java.net.*;
import java.io.*;
import java.util.Locale;

/** DNS policy is installed on the connection manager, preventing validation/connect rebinding. */
@Service
public class SafeRemoteImageImporter {
    public record Download(byte[] bytes,String mime,String filename) {}
    public static URI validateUrl(String url) {
        try {
            if(url==null||url.length()>4096)blocked();
            URI uri=URI.create(url);
            if(!"https".equalsIgnoreCase(uri.getScheme())||uri.getHost()==null||uri.getUserInfo()!=null||uri.getFragment()!=null||(uri.getPort()!=-1&&uri.getPort()!=443))blocked();
            String host=uri.getHost().toLowerCase(Locale.ROOT);
            if(host.equals("localhost")||host.endsWith(".localhost")||host.endsWith(".local")||host.endsWith(".internal")||host.contains("%"))blocked();
            for(var ip:InetAddress.getAllByName(host))validateAddress(ip);
            return uri;
        } catch(IllegalArgumentException|UnknownHostException ex) {throw new VisualReferenceException("REMOTE_IMAGE_BLOCKED","This image URL cannot be accessed safely.");}
    }
    public static void validateAddress(InetAddress ip) {
        if(ip.isAnyLocalAddress()||ip.isLoopbackAddress()||ip.isLinkLocalAddress()||ip.isSiteLocalAddress()||ip.isMulticastAddress())blocked();
        if(ip.getHostAddress().equals("168.63.129.16"))blocked();
        byte[] b=ip.getAddress();int first=Byte.toUnsignedInt(b[0]);
        if(b.length==4) {
            int second=Byte.toUnsignedInt(b[1]);
            if(first==0||first==10||first==127||first>=224||first==169&&second==254||first==172&&second>=16&&second<=31||first==192&&(second==168||second==0)||first==100&&second>=64&&second<=127||first==198&&(second==18||second==19))blocked();
        } else {
            // Only globally routed native IPv6; exclude ULA, mapped, NAT64, Teredo and 6to4 tunnels.
            if((first&0xe0)!=0x20 || first==0x20&&b[1]==0x02 || first==0x20&&b[1]==0x01&&b[2]==0&&b[3]==0)blocked();
        }
    }
    private static void blocked(){throw new VisualReferenceException("REMOTE_IMAGE_BLOCKED","This image URL cannot be accessed safely.");}
    public Download download(String url) {
        URI uri=validateUrl(url);
        long deadline=System.nanoTime()+java.time.Duration.ofSeconds(45).toNanos();
        DnsResolver resolver=new DnsResolver(){
            public InetAddress[] resolve(String host)throws UnknownHostException {var ips=InetAddress.getAllByName(host);for(var ip:ips)validateAddress(ip);return ips;}
            public String resolveCanonicalHostname(String host)throws UnknownHostException {return host;}
        };
        var config=RequestConfig.custom().setConnectionRequestTimeout(Timeout.ofSeconds(5)).setResponseTimeout(Timeout.ofSeconds(15)).build();
        var connection=org.apache.hc.client5.http.config.ConnectionConfig.custom().setConnectTimeout(Timeout.ofSeconds(5)).setSocketTimeout(Timeout.ofSeconds(15)).build();
        try(var manager=PoolingHttpClientConnectionManagerBuilder.create().setDnsResolver(resolver).setDefaultConnectionConfig(connection).build();
            var client=HttpClients.custom().setConnectionManager(manager).setDefaultRequestConfig(config).disableRedirectHandling().disableAutomaticRetries().disableContentCompression().build()) {
            for(int hop=0;hop<=3;hop++) {
                var request=new HttpGet(uri);request.setHeader("Accept","image/png,image/jpeg,image/webp,image/gif,image/svg+xml");
                try(var response=client.execute(request)) {
                    try {
                    int code=response.getCode();
                    if(code>=300&&code<400) {
                        var location=response.getFirstHeader("Location");if(location==null||hop==3)blocked();
                        uri=validateUrl(uri.resolve(location.getValue()).toString());request.cancel();continue;
                    }
                    if(code!=200||response.getEntity()==null)blocked();
                    var entity=response.getEntity();if(entity.getContentLength()>ReferenceImagePolicy.MAX_BYTES)throw new VisualReferenceException("REMOTE_IMAGE_TOO_LARGE","The remote image exceeds 25 MB.");
                    String mime=java.util.Objects.toString(entity.getContentType(),"").split(";",2)[0].trim().toLowerCase(Locale.ROOT);
                    try(var input=entity.getContent()) {
                        var output=new ByteArrayOutputStream();byte[] buffer=new byte[8192];int count;
                        while((count=input.read(buffer))!=-1) {
                            if(System.nanoTime()>deadline) {request.cancel();throw new IOException("Download deadline exceeded");}
                            if(output.size()+count>ReferenceImagePolicy.MAX_BYTES){request.cancel();throw new VisualReferenceException("REMOTE_IMAGE_TOO_LARGE","The remote image exceeds 25 MB.");}
                            output.write(buffer,0,count);
                        }
                        byte[] bytes=output.toByteArray();ReferenceImagePolicy.validate(bytes,mime);
                        return new Download(bytes,mime,"remote-reference");
                    }
                    } finally { response.close(org.apache.hc.core5.io.CloseMode.IMMEDIATE); }
                }
            }
            throw new VisualReferenceException("REMOTE_IMAGE_BLOCKED","Too many redirects.");
        } catch(IOException ex) {throw new VisualReferenceException("REMOTE_IMAGE_BLOCKED","The image could not be downloaded safely within the allowed time.");}
    }
}
