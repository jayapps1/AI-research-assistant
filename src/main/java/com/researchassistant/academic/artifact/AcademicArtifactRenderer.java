package com.researchassistant.academic.artifact;

import org.springframework.stereotype.Component;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import javax.imageio.ImageIO;
import java.util.List;

/** Local diagram/chart provider. It renders supplied labels and values; it generates no empirical data. */
@Component
public class AcademicArtifactRenderer {
    public byte[] diagram(List<String> labels) {return render(labels,null,"DIAGRAM");}
    public byte[] chart(List<String> labels,List<Double> values,String type) {return render(labels,values,type);}
    private byte[] render(List<String> labels,List<Double> values,String type) {
        int width=1000,height=values==null?Math.max(240,labels.size()*100+40):620;
        var image=new BufferedImage(width,height,BufferedImage.TYPE_INT_RGB);var g=image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(Color.WHITE);g.fillRect(0,0,width,height);g.setFont(new Font("SansSerif",Font.PLAIN,17));
        if(values==null)for(int i=0;i<labels.size();i++) {
            int y=20+i*100;g.setColor(new Color(229,238,249));g.fillRoundRect(50,y,900,66,12,12);g.setColor(new Color(35,60,95));g.drawRoundRect(50,y,900,66,12,12);
            String label=labels.get(i);for(int part=0;part<Math.min(2,(label.length()+89)/90);part++)g.drawString(label.substring(part*90,Math.min(label.length(),(part+1)*90)),70,y+27+part*22);
            if(i<labels.size()-1){g.drawLine(500,y+66,500,y+98);g.drawLine(500,y+98,493,y+87);g.drawLine(500,y+98,507,y+87);}
        } else {
            double min=Math.min(0,values.stream().mapToDouble(Double::doubleValue).min().orElse(0)),max=Math.max(0,values.stream().mapToDouble(Double::doubleValue).max().orElse(1));if(max==min)max=min+1;
            g.setColor(Color.DARK_GRAY);g.drawLine(70,30,70,510);g.drawLine(70,510,960,510);
            int previousX=0,previousY=0;double total=values.stream().mapToDouble(Double::doubleValue).sum(),angle=0;
            for(int i=0;i<values.size();i++) {
                int x=95+(int)(i*840.0/Math.max(1,values.size())),y=490-(int)((values.get(i)-min)*430/(max-min));
                g.setColor(new Color(45+(i*27)%170,90+(i*19)%130,150+(i*13)%95));
                if(type.equals("PIE")&&min>=0&&total>0){int arc=(int)Math.round(values.get(i)/total*360);g.fillArc(70,60,420,420,(int)angle,arc);angle+=arc;g.drawString(labels.get(i)+": "+values.get(i),520,65+i*27);}
                else if(type.equals("LINE")||type.equals("SCATTER")){g.fillOval(x-5,y-5,10,10);if(type.equals("LINE")&&i>0)g.drawLine(previousX,previousY,x,y);}
                else {int baseline=490-(int)((0-min)*430/(max-min));g.fillRect(x,Math.min(y,baseline),Math.max(6,740/values.size()),Math.max(1,Math.abs(y-baseline)));}
                if(!type.equals("PIE")){g.setColor(Color.DARK_GRAY);g.drawString(labels.get(i).substring(0,Math.min(12,labels.get(i).length())),x,540+(i%2)*20);g.drawString(values.get(i).toString(),x,Math.max(20,y-7));}
                previousX=x;previousY=y;
            }
        }
        g.dispose();try{var out=new ByteArrayOutputStream();ImageIO.write(image,"png",out);return out.toByteArray();}catch(IOException e){throw new IllegalStateException("Artifact image rendering failed",e);}
    }
}
