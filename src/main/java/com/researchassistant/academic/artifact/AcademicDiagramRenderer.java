package com.researchassistant.academic.artifact;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;
import java.util.List;
import javax.imageio.ImageIO;
import org.springframework.stereotype.Component;

/** Layered orthogonal layout. Feedback and long edges use exterior lanes, never node interiors. */
@Component
public class AcademicDiagramRenderer {
    private static final int NODE_W=380,ROW_H=300,PAD=100,GAP=85;
    private static final Color INK=new Color(29,46,65),LINE=new Color(67,91,117);
    public record Box(int x,int y,int width,int height) {int centerX(){return x+width/2;}int bottom(){return y+height;}int right(){return x+width;}int centerY(){return y+height/2;}}
    public record Layout(int width,int height,Map<String,Box> boxes,Set<Integer> feedback) {}
    public Layout layout(AcademicDiagramDefinition definition) {
        Map<String,Integer> state=new HashMap<>(),ranks=new LinkedHashMap<>();Set<Integer> feedback=new HashSet<>();
        for(var n:definition.nodes()){ranks.put(n.id(),0);visit(n.id(),definition,state,feedback);}
        for(int round=0;round<definition.nodes().size();round++)for(int i=0;i<definition.edges().size();i++)if(!feedback.contains(i)){var e=definition.edges().get(i);ranks.put(e.to(),Math.max(ranks.get(e.to()),ranks.get(e.from())+1));}
        var levels=new TreeMap<Integer,List<AcademicDiagramDefinition.Node>>();for(var n:definition.nodes())levels.computeIfAbsent(ranks.get(n.id()),k->new ArrayList<>()).add(n);
        var boxes=new LinkedHashMap<String,Box>();int row=0,maxColumns=levels.values().stream().mapToInt(v->Math.min(4,v.size())).max().orElse(1);
        for(var level:levels.values()) {
            int columns=Math.min(4,level.size());maxColumns=Math.max(maxColumns,columns);
            for(int i=0;i<level.size();i++){var node=level.get(i);int h=node.shape()==AcademicDiagramDefinition.Shape.DECISION?220:Math.min(220,Math.max(150,55+((node.label().length()+23)/24)*24));boxes.put(node.id(),new Box(PAD+(maxColumns-Math.min(4,level.size()-(i/4)*4))*(NODE_W+GAP)/2+(i%4)*(NODE_W+GAP),145+(row+i/4)*ROW_H,NODE_W,h));}
            row+=(level.size()+3)/4;
        }
        int lanes=0;for(int i=0;i<definition.edges().size();i++){var e=definition.edges().get(i);if(feedback.contains(i)||boxes.get(e.to()).y()<=boxes.get(e.from()).y()||boxes.get(e.to()).y()-boxes.get(e.from()).y()>ROW_H)lanes++;}
        // Exterior labels need their own margin, in addition to the connector lanes.
        int width=PAD*2+maxColumns*NODE_W+(maxColumns-1)*GAP+lanes*28+(lanes>0?240:0);
        return new Layout(width,Math.max(480,145+row*ROW_H),Collections.unmodifiableMap(boxes),Set.copyOf(feedback));
    }
    private static void visit(String id,AcademicDiagramDefinition def,Map<String,Integer> state,Set<Integer> feedback) {
        if(state.getOrDefault(id,0)!=0)return;state.put(id,1);
        for(int i=0;i<def.edges().size();i++){var e=def.edges().get(i);if(!e.from().equals(id))continue;if(state.getOrDefault(e.to(),0)==1)feedback.add(i);else visit(e.to(),def,state,feedback);}
        state.put(id,2);
    }
    public byte[] render(AcademicDiagramDefinition definition) {
        Layout layout=layout(definition);var image=new BufferedImage(layout.width(),layout.height(),BufferedImage.TYPE_INT_RGB);var g=image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(Color.WHITE);g.fillRect(0,0,image.getWidth(),image.getHeight());g.setColor(INK);g.setFont(new Font("SansSerif",Font.BOLD,28));
        int titleY=44;for(String line:wrap(g,definition.title(),layout.width()-PAD*2)){g.drawString(line,PAD,titleY);titleY+=33;}
        g.setFont(new Font("SansSerif",Font.PLAIN,19));g.setColor(new Color(94,111,129));g.drawString("Proposed design / supplied relationships",PAD,Math.max(96,titleY+8));
        int exterior=layout.boxes().values().stream().mapToInt(Box::right).max().orElse(500)+45,lane=0;
        g.setStroke(new BasicStroke(2.5f));
        for(int i=0;i<definition.edges().size();i++) {
            var e=definition.edges().get(i);Box from=layout.boxes().get(e.from()),to=layout.boxes().get(e.to());var path=new Path2D.Double();g.setColor(LINE);
            if(layout.feedback().contains(i)||to.y()<=from.y()) {
                // Leave and enter through row gutters: a horizontal side exit can
                // cut through siblings in a wide architecture or branching graph.
                int x=exterior+(lane++)*28,departure=from.y()+250,arrival=to.y()-35;
                path.moveTo(from.right(),from.centerY());
                if(from.right()+45==exterior)path.lineTo(x,from.centerY());
                else {int exit=from.right()+28;path.lineTo(exit,from.centerY());path.lineTo(exit,departure);path.lineTo(x,departure);}
                path.lineTo(x,arrival);path.lineTo(to.centerX(),arrival);path.lineTo(to.centerX(),to.y());g.draw(path);arrow(g,to.centerX(),to.y()-12,to.centerX(),to.y());label(g,e.label(),x+8,(from.centerY()+arrival)/2);
            } else if(to.y()-from.y()>ROW_H) {
                int x=exterior+(lane++)*28,y=to.y()-35,departure=from.y()+250;path.moveTo(from.centerX(),from.bottom());path.lineTo(from.centerX(),departure);path.lineTo(x,departure);path.lineTo(x,y);path.lineTo(to.centerX(),y);path.lineTo(to.centerX(),to.y());g.draw(path);arrow(g,to.centerX(),to.y()-12,to.centerX(),to.y());label(g,e.label(),x+8,(departure+y)/2);
            } else {
                int middle=from.bottom()+(to.y()-from.bottom())/2;path.moveTo(from.centerX(),from.bottom());path.lineTo(from.centerX(),middle);path.lineTo(to.centerX(),middle);path.lineTo(to.centerX(),to.y());g.draw(path);arrow(g,to.centerX(),to.y()-12,to.centerX(),to.y());
                if(from.centerX()==to.centerX())labelLeft(g,e.label(),from.centerX(),middle-10);else label(g,e.label(),(from.centerX()+to.centerX())/2+10,middle-10);
            }
        }
        for(var node:definition.nodes())drawNode(g,node,layout.boxes().get(node.id()));
        g.dispose();try{var out=new ByteArrayOutputStream();ImageIO.write(image,"png",out);return out.toByteArray();}catch(IOException ex){throw new IllegalStateException("Technical figure rendering failed",ex);}
    }
    private static void drawNode(Graphics2D g,AcademicDiagramDefinition.Node node,Box b) {
        Shape shape;Color fill;int inset=22;
        switch(node.shape()) {
            case DECISION -> {shape=new Polygon(new int[]{b.centerX(),b.right(),b.centerX(),b.x()},new int[]{b.y(),b.centerY(),b.bottom(),b.centerY()},4);fill=new Color(255,245,222);inset=100;}
            case INPUT_OUTPUT -> {shape=new Polygon(new int[]{b.x()+30,b.right(),b.right()-30,b.x()},new int[]{b.y(),b.y(),b.bottom(),b.bottom()},4);fill=new Color(231,246,242);inset=38;}
            case TERMINATOR -> {shape=new RoundRectangle2D.Double(b.x(),b.y(),b.width(),b.height(),b.height(),b.height());fill=new Color(224,235,248);inset=36;}
            case DATABASE -> {shape=new RoundRectangle2D.Double(b.x(),b.y(),b.width(),b.height(),35,35);fill=new Color(237,237,248);inset=25;}
            default -> {shape=new RoundRectangle2D.Double(b.x(),b.y(),b.width(),b.height(),20,20);fill=new Color(239,245,250);}
        }
        g.setColor(fill);g.fill(shape);g.setColor(LINE);g.setStroke(new BasicStroke(2));g.draw(shape);
        if(node.shape()==AcademicDiagramDefinition.Shape.DATABASE)g.draw(new Arc2D.Double(b.x(),b.y()+7,b.width(),30,180,180,Arc2D.OPEN));
        g.setFont(new Font("SansSerif",Font.PLAIN,23));var lines=wrap(g,node.label(),b.width()-2*inset);
        // Bounded labels can still be long: reduce font only as far as readable 18px.
        while(lines.size()*29>b.height()-(node.shape()==AcademicDiagramDefinition.Shape.DECISION?80:30)&&g.getFont().getSize()>18){g.setFont(g.getFont().deriveFont((float)g.getFont().getSize()-1));lines=wrap(g,node.label(),b.width()-2*inset);}
        int y=b.centerY()-(lines.size()-1)*27/2+8;g.setColor(INK);for(String text:lines){g.drawString(text,b.centerX()-g.getFontMetrics().stringWidth(text)/2,y);y+=27;}
        if(!Objects.toString(node.group(),"").isBlank()){g.setFont(new Font("SansSerif",Font.BOLD,17));g.setColor(LINE);g.drawString(node.group(),b.x()+4,b.y()-13);}
    }
    private static void labelLeft(Graphics2D g,String text,int x,int y) {
        if(text==null||text.isBlank())return;
        g.setFont(new Font("SansSerif",Font.BOLD,18));
        int width=wrap(g,text,220).stream().mapToInt(s->g.getFontMetrics().stringWidth(s)).max().orElse(0);
        label(g,text,x-width-14,y);
    }
    private static void label(Graphics2D g,String text,int x,int y) {
        if(text==null||text.isBlank())return;g.setFont(new Font("SansSerif",Font.BOLD,18));var lines=wrap(g,text,220);int width=lines.stream().mapToInt(s->g.getFontMetrics().stringWidth(s)).max().orElse(0);
        g.setColor(Color.WHITE);g.fillRoundRect(x-5,y-20,width+12,lines.size()*24+6,6,6);g.setColor(LINE);for(String line:lines){g.drawString(line,x,y);y+=24;}
    }
    private static void arrow(Graphics2D g,int x1,int y1,int x2,int y2){double angle=Math.atan2(y2-y1,x2-x1);var p=new Path2D.Double();p.moveTo(x2,y2);p.lineTo(x2-12*Math.cos(angle-.45),y2-12*Math.sin(angle-.45));p.lineTo(x2-12*Math.cos(angle+.45),y2-12*Math.sin(angle+.45));p.closePath();g.fill(p);}
    private static List<String> wrap(Graphics2D g,String text,int width) {
        var lines=new ArrayList<String>();
        for(String paragraph:Objects.toString(text, "").split("\\n",-1)) {
            String line="";
            for(String word:paragraph.strip().split("\\s+")) {
                if(word.isEmpty())continue;
                if(!line.isEmpty()&&g.getFontMetrics().stringWidth(line+" "+word)>width){lines.add(line);line="";}
                // Split only individual words that cannot fit the available width.
                for(char c:word.toCharArray()) {
                    if(g.getFontMetrics().stringWidth(line+c)>width){lines.add(line);line="";}
                    line+=c;
                }
                line+=" ";
            }
            if(!line.isBlank())lines.add(line.strip());
        }
        return lines;
    }
}
