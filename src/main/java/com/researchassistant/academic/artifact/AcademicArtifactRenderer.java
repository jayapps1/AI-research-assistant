package com.researchassistant.academic.artifact;

import org.springframework.stereotype.Component;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import javax.imageio.ImageIO;
import java.util.*;
import java.util.List;

/** Controlled high resolution rendering. No inferred architecture links or fabricated values. */
@Component
public class AcademicArtifactRenderer {
    private static final Color INK=new Color(28,45,65),BLUE=new Color(38,88,133),LIGHT=new Color(239,245,250);
    public byte[] diagram(List<String> labels){return diagram(labels,false);}
    public byte[] flowchart(List<String> labels){return diagram(labels,true);}
    private byte[] diagram(List<String> labels,boolean sequence) {
        int width=1600;var probe=new BufferedImage(1,1,BufferedImage.TYPE_INT_RGB).createGraphics();probe.setFont(new Font("SansSerif",Font.PLAIN,26));
        var wrapped=labels.stream().map(label->wrap(probe,label,sequence?1120:620)).toList();probe.dispose();
        int[] heights=wrapped.stream().mapToInt(lines->Math.max(112,lines.size()*36+48)).toArray();
        int height=140;
        if(sequence)for(int h:heights)height+=h+76;
        else for(int i=0;i<heights.length;i+=2)height+=Math.max(heights[i],i+1<heights.length?heights[i+1]:0)+32;
        var image=new BufferedImage(width,height,BufferedImage.TYPE_INT_RGB);var g=canvas(image);
        title(g,sequence?"PROJECT WORKFLOW":"PROJECT COMPONENTS",sequence?"Sequence supplied in generation instructions":"Project concepts; connections are not inferred");
        int y=130;
        for(int i=0;i<labels.size();i++) {
            int x=sequence?200:72+(i%2)*754,w=sequence?1200:702;
            int h=sequence?heights[i]:Math.max(heights[i-i%2],i-i%2+1<heights.length?heights[i-i%2+1]:0);
            g.setColor(LIGHT);g.fillRoundRect(x,y,w,h,24,24);g.setColor(BLUE);g.setStroke(new BasicStroke(2));g.drawRoundRect(x,y,w,h,24,24);
            g.setFont(new Font("SansSerif",Font.BOLD,20));g.drawString(String.format("%02d",i+1),x+24,y+32);
            g.setFont(new Font("SansSerif",Font.PLAIN,26));g.setColor(INK);
            for(int line=0;line<wrapped.get(i).size();line++)g.drawString(wrapped.get(i).get(line),x+26,y+68+line*36);
            if(sequence && i<labels.size()-1){g.setColor(BLUE);g.setStroke(new BasicStroke(3));int end=y+h+62;g.drawLine(width/2,y+h,width/2,end);g.fillPolygon(new int[]{width/2-9,width/2+9,width/2},new int[]{end-13,end-13,end},3);}
            if(sequence)y+=h+76;else if(i%2==1||i==labels.size()-1)y+=h+32;
        }
        g.dispose();return png(image);
    }
    public byte[] chart(List<String> labels,List<Double> values,String type) {
        if(labels.size()!=values.size()||values.isEmpty()||values.stream().anyMatch(v->v==null||!Double.isFinite(v)))throw new IllegalArgumentException("Finite matching chart values required");
        int width=1800,height=Math.max(1000,180+labels.size()*70);var image=new BufferedImage(width,height,BufferedImage.TYPE_INT_RGB);var g=canvas(image);
        title(g,type+" CHART","Supplied numeric values ? no synthesized measurements");
        double min=Math.min(0,values.stream().mapToDouble(Double::doubleValue).min().orElse(0)),max=Math.max(0,values.stream().mapToDouble(Double::doubleValue).max().orElse(1));if(min==max)max=min+1;
        if(type.equals("PIE")) {
            double total=values.stream().mapToDouble(Double::doubleValue).sum();if(min<0||total<=0)throw new IllegalArgumentException("Invalid pie values");
            double angle=0;for(int i=0;i<values.size();i++){double arc=values.get(i)/total*360;g.setColor(palette(i));g.fill(new java.awt.geom.Arc2D.Double(80,160,720,720,angle,arc,java.awt.geom.Arc2D.PIE));angle+=arc;}
        } else {
            int left=type.equals("BAR")?600:130,right=1650,top=170,bottom=height-220;
            g.setFont(new Font("SansSerif",Font.PLAIN,22));g.setStroke(new BasicStroke(1));
            for(int tick=0;tick<=5;tick++) {
                double value=min+(max-min)*tick/5;g.setColor(new Color(220,227,233));
                if(type.equals("BAR")){int x=left+(right-left)*tick/5;g.drawLine(x,top-20,x,bottom+30);g.setColor(INK);g.drawString(format(value),x-20,bottom+65);}
                else {int y=bottom-(bottom-top)*tick/5;g.drawLine(left,y,right,y);g.setColor(INK);g.drawString(format(value),25,y+8);}
            }
            int px=0,py=0;
            for(int i=0;i<values.size();i++) {
                g.setColor(palette(i));
                if(type.equals("BAR")) {
                    int y=top+i*(bottom-top)/Math.max(1,values.size()),zero=left+(int)((0-min)/(max-min)*(right-left)),x=left+(int)((values.get(i)-min)/(max-min)*(right-left));
                    g.fillRoundRect(Math.min(zero,x),y,Math.max(2,Math.abs(x-zero)),38,8,8);g.setColor(INK);g.drawString(format(values.get(i)),Math.min(right+10,Math.max(x,zero)+12),y+28);
                    g.setFont(new Font("SansSerif",Font.PLAIN,22));var lines=wrap(g,labels.get(i),500);for(int j=0;j<lines.size();j++)g.drawString(lines.get(j),70,y+20+j*26);
                } else {
                    int x=left+(int)((right-left)*(i+.5)/values.size()),y=bottom-(int)((values.get(i)-min)/(max-min)*(bottom-top));
                    g.setColor(BLUE);g.setStroke(new BasicStroke(4));if(i>0)g.drawLine(px,py,x,y);g.fillOval(x-7,y-7,14,14);g.drawString((i+1)+": "+format(values.get(i)),x-20,y-18);g.drawString(Integer.toString(i+1),x-5,bottom+35);px=x;py=y;
                }
            }
        }
        if(!type.equals("BAR")) {
            g.setFont(new Font("SansSerif",Font.PLAIN,22));int y=type.equals("PIE")?180:height-145;
            for(int i=0;i<labels.size();i++){int x=type.equals("PIE")?870:80+(i%3)*560;if(!type.equals("PIE")&&i%3==0&&i>0)y+=32;g.setColor(palette(i));g.fillRect(x,y-18,18,18);g.setColor(INK);g.drawString((i+1)+". "+labels.get(i)+" = "+format(values.get(i)),x+28,y);if(type.equals("PIE"))y+=40;}
        }
        g.dispose();return png(image);
    }
    private static Graphics2D canvas(BufferedImage image){var g=image.createGraphics();g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);g.setColor(Color.WHITE);g.fillRect(0,0,image.getWidth(),image.getHeight());return g;}
    private static void title(Graphics2D g,String title,String subtitle){g.setColor(INK);g.setFont(new Font("SansSerif",Font.BOLD,30));g.drawString(title,72,55);g.setFont(new Font("SansSerif",Font.PLAIN,21));g.setColor(new Color(90,107,124));g.drawString(subtitle,72,92);}
    private static List<String> wrap(Graphics2D g,String text,int width){var lines=new ArrayList<String>();String line="";for(String word:text.split("\\s+")){if(!line.isEmpty()&&g.getFontMetrics().stringWidth(line+" "+word)>width){lines.add(line);line="";}for(char ch:word.toCharArray()){if(g.getFontMetrics().stringWidth(line+ch)>width){lines.add(line);line="";}line+=ch;}line+=" ";}if(!line.isBlank())lines.add(line.strip());return lines;}
    private static Color palette(int index){return new Color[]{BLUE,new Color(46,125,114),new Color(179,119,48),new Color(116,92,153),new Color(166,76,87)}[index%5];}
    private static String format(double n){return java.math.BigDecimal.valueOf(n).stripTrailingZeros().toPlainString();}
    private static byte[] png(BufferedImage image){try{var out=new ByteArrayOutputStream();ImageIO.write(image,"png",out);return out.toByteArray();}catch(IOException ex){throw new IllegalStateException("Rendering failed",ex);}}
}
