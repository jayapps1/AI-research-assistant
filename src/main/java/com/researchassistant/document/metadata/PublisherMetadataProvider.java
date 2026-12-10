package com.researchassistant.document.metadata;

import com.researchassistant.reference.service.ReferenceNormalizationService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.regex.Pattern;

/** Explicitly configured publisher hosts only; HTML prose is never identity evidence. */
@Component
public class PublisherMetadataProvider implements BibliographicMetadataProvider {
    private final boolean enabled;
    private final Set<String> hosts;
    private final HttpClient client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).followRedirects(HttpClient.Redirect.NEVER).build();
    public PublisherMetadataProvider(@Value("${research-assistant.metadata.external.enabled:false}") boolean enabled,
            @Value("${research-assistant.metadata.publisher-hosts:}") String hosts){
        this.enabled=enabled;this.hosts=new HashSet<>(Arrays.asList(hosts.toLowerCase(Locale.ROOT).split(",\\s*")));
    }
    public String name(){return "Publisher";}
    public boolean available(){return enabled&&!hosts.equals(Set.of(""));}
    public Optional<BibliographicMetadata> resolve(BibliographicMetadata seed){
        if(!available()||seed.url()==null)return Optional.empty();
        try {
            URI uri=URI.create(seed.url());
            if(!"https".equals(uri.getScheme())||uri.getUserInfo()!=null||uri.getPort()!=-1||!hosts.contains(uri.getHost()))return Optional.empty();
            for(var address:InetAddress.getAllByName(uri.getHost()))if(address.isAnyLocalAddress()||address.isLoopbackAddress()||address.isLinkLocalAddress()||address.isSiteLocalAddress()||address.isMulticastAddress())return Optional.empty();
            var response=client.send(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(4)).header("Accept","text/html").GET().build(),HttpResponse.BodyHandlers.ofInputStream());
            try(var input=response.body()){
                if(response.statusCode()!=200||!response.headers().firstValue("Content-Type").orElse("").contains("text/html"))return Optional.empty();
                byte[] bytes=input.readNBytes(1_000_001);if(bytes.length>1_000_000)return Optional.empty();
                return parse(new String(bytes,StandardCharsets.UTF_8),uri.toString());
            }
        }catch(Exception unavailable){return Optional.empty();}
    }
    static Optional<BibliographicMetadata> parse(String html,String url){
        Map<String,List<String>> values=new LinkedHashMap<>();
        var tags=Pattern.compile("(?is)<meta\\b([^>]+)>").matcher(html);
        while(tags.find()){
            Map<String,String> attrs=new HashMap<>();
            var attr=Pattern.compile("([\\w:-]+)\\s*=\\s*([\"'])(.*?)\\2",Pattern.DOTALL).matcher(tags.group(1));
            while(attr.find())attrs.put(attr.group(1).toLowerCase(Locale.ROOT),attr.group(3).replace("&amp;","&").replace("&quot;","\""));
            String name=attrs.getOrDefault("name",attrs.get("property")),value=attrs.get("content");
            if(name!=null&&value!=null)values.computeIfAbsent(name.toLowerCase(Locale.ROOT),k->new ArrayList<>()).add(value);
        }
        String title=first(values,"citation_title"),authors=String.join("; ",values.getOrDefault("citation_author",List.of()));
        String date=first(values,"citation_publication_date");if(date==null)date=first(values,"citation_date");
        var year=Pattern.compile("\\b(19\\d{2}|20\\d{2})\\b").matcher(Objects.toString(date,""));
        Integer published=year.find()?Integer.valueOf(year.group(1)):null;
        if(title==null||authors.isBlank()||published==null)return Optional.empty();
        String journal=first(values,"citation_journal_title"),conference=first(values,"citation_conference_title");
        String pages=first(values,"citation_firstpage"),last=first(values,"citation_lastpage");if(pages!=null&&last!=null)pages+="-"+last;
        return Optional.of(new BibliographicMetadata(title,authors,published,journal,conference,first(values,"citation_publisher"),first(values,"citation_volume"),first(values,"citation_issue"),pages,
                new ReferenceNormalizationService().normalizeDoi(first(values,"citation_doi")),null,first(values,"citation_issn"),url,conference!=null?"CONFERENCE_PAPER":journal!=null?"JOURNAL_ARTICLE":"REPORT",null,"PUBLISHER",.95));
    }
    private static String first(Map<String,List<String>> values,String key){var list=values.get(key);return list==null||list.isEmpty()?null:list.getFirst();}
}
