package com.researchassistant.evidence.service;

import java.nio.charset.StandardCharsets;
import java.util.Set;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;

/** Shared upload/import content checks. SVG never permits active or remote content. */
public final class ReferenceImagePolicy {
    public static final int MAX_BYTES=25*1024*1024;
    public static final Set<String> MIMES=Set.of("image/png","image/jpeg","image/jpg","image/webp","image/gif","image/svg+xml");
    private ReferenceImagePolicy() {}
    public static void validate(byte[] bytes,String mime) {
        if(bytes.length==0 || bytes.length>MAX_BYTES) throw new VisualReferenceException("REMOTE_IMAGE_TOO_LARGE","Image must be nonempty and no larger than 25 MB.");
        if(mime==null || !MIMES.contains(mime)) invalid();
        boolean valid=switch(mime) {
            case "image/png" -> bytes.length>8 && java.util.Arrays.equals(java.util.Arrays.copyOf(bytes,8),new byte[]{(byte)137,80,78,71,13,10,26,10});
            case "image/jpeg","image/jpg" -> bytes.length>3 && bytes[0]==(byte)255 && bytes[1]==(byte)216 && bytes[2]==(byte)255;
            case "image/gif" -> bytes.length>6 && new String(bytes,0,6,StandardCharsets.US_ASCII).matches("GIF8[79]a");
            case "image/webp" -> bytes.length>12 && new String(bytes,0,4,StandardCharsets.US_ASCII).equals("RIFF") && new String(bytes,8,4,StandardCharsets.US_ASCII).equals("WEBP");
            case "image/svg+xml" -> safeSvg(bytes);
            default -> false;
        };
        if(!valid) invalid();
    }
    private static boolean safeSvg(byte[] bytes) {
        try {
            var factory=DocumentBuilderFactory.newInstance();factory.setNamespaceAware(true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities",false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities",false);
            factory.setFeature(javax.xml.XMLConstants.FEATURE_SECURE_PROCESSING,true);
            factory.setAttribute(javax.xml.XMLConstants.ACCESS_EXTERNAL_DTD,"");
            factory.setAttribute(javax.xml.XMLConstants.ACCESS_EXTERNAL_SCHEMA,"");
            factory.setXIncludeAware(false);factory.setExpandEntityReferences(false);
            var root=factory.newDocumentBuilder().parse(new ByteArrayInputStream(bytes)).getDocumentElement();
            if(!"svg".equals(root.getLocalName()))return false;
            var nodes=root.getElementsByTagName("*");
            for(int i=-1;i<nodes.getLength();i++) {
                var node=i<0?root:nodes.item(i);
                if(!"http://www.w3.org/2000/svg".equals(node.getNamespaceURI()))return false;
                if(Set.of("script","foreignObject","style","image","use","animate","set","a").contains(node.getLocalName()))return false;
                var attrs=node.getAttributes();
                for(int j=0;j<attrs.getLength();j++) {
                    String name=attrs.item(j).getNodeName().toLowerCase(java.util.Locale.ROOT);
                    String value=attrs.item(j).getNodeValue().toLowerCase(java.util.Locale.ROOT);
                    if(name.startsWith("on") || name.contains("href") || name.equals("style")&&(value.contains("\\")||value.contains("@")) || value.contains("url(") || value.contains("javascript:"))return false;
                }
            }
            return true;
        } catch(Exception e) { return false; }
    }
    private static void invalid(){throw new VisualReferenceException("INVALID_IMAGE_MIME","Upload a valid PNG, JPEG, WEBP, GIF or passive SVG image matching its MIME type.");}
}
