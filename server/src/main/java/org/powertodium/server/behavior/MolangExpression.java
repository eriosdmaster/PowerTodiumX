package org.powertodium.server.behavior;
import java.util.Map;
import java.util.Locale;
public final class MolangExpression {
 private MolangExpression(){}
 public static double evaluate(String source,Map<String,Double> variables){
  if(source==null||source.isBlank())return 0;String s=source.trim();if(s.startsWith("return "))s=s.substring(7).trim();if(s.endsWith(";"))s=s.substring(0,s.length()-1);
  Parser p=new Parser(s,variables==null?Map.of():variables);double v=p.conditional();if(p.t.type!=Type.END)throw new IllegalArgumentException("Unexpected Molang token: "+p.t.text);if(!Double.isFinite(v))throw new IllegalArgumentException("Non-finite Molang result");return v;
 }
 public static boolean test(String s,Map<String,Double> v){return evaluate(s,v)!=0;}
 enum Type{NUM,ID,OP,LP,RP,COMMA,Q,COLON,END} record Token(Type type,String text,double n){}
 static final class Parser{
  final String s;final Map<String,Double> vars;int i;Token t;
  Parser(String s,Map<String,Double>v){this.s=s;vars=v;next();}
  void next(){while(i<s.length()&&Character.isWhitespace(s.charAt(i)))i++;if(i==s.length()){t=new Token(Type.END,"",0);return;}char c=s.charAt(i);
   if(Character.isDigit(c)||c=='.'){int a=i++;while(i<s.length()&&(Character.isDigit(s.charAt(i))||s.charAt(i)=='.'))i++;String x=s.substring(a,i);t=new Token(Type.NUM,x,Double.parseDouble(x));return;}
   if(Character.isLetter(c)||c=='_'){int a=i++;while(i<s.length()&&(Character.isLetterOrDigit(s.charAt(i))||"_.:".indexOf(s.charAt(i))>=0))i++;t=new Token(Type.ID,s.substring(a,i),0);return;}
   if(c=='('){i++;t=new Token(Type.LP,"(",0);return;}if(c==')'){i++;t=new Token(Type.RP,")",0);return;}if(c==','){i++;t=new Token(Type.COMMA,",",0);return;}if(c=='?'){i++;t=new Token(Type.Q,"?",0);return;}if(c==':'){i++;t=new Token(Type.COLON,":",0);return;}
   String op=i+1<s.length()?s.substring(i,i+2):"";if(java.util.Set.of("==","!=","<=",">=","&&","||").contains(op)){i+=2;t=new Token(Type.OP,op,0);return;}if("+-*/%!<>^".indexOf(c)>=0){i++;t=new Token(Type.OP,""+c,0);return;}throw new IllegalArgumentException("Invalid Molang character: "+c);
  }
  boolean op(String x){return t.type==Type.OP&&t.text.equals(x);}boolean take(String x){if(op(x)){next();return true;}return false;}void expect(Type x){if(t.type!=x)throw new IllegalArgumentException("Expected "+x+", got "+t.text);next();}
  double conditional(){double v=or();if(t.type==Type.Q){next();double y=conditional();expect(Type.COLON);double n=conditional();return v!=0?y:n;}return v;}
  double or(){double v=and();while(take("||")){double r=and();v=v!=0||r!=0?1:0;}return v;}
  double and(){double v=eq();while(take("&&")){double r=eq();v=v!=0&&r!=0?1:0;}return v;}
  double eq(){double v=cmp();while(op("==")||op("!=")){String o=t.text;next();double r=cmp();v=(o.equals("==")?v==r:v!=r)?1:0;}return v;}
  double cmp(){double v=add();while(op("<")||op(">")||op("<=")||op(">=")){String o=t.text;next();double r=add();v=switch(o){case "<"->v<r?1:0;case ">"->v>r?1:0;case "<="->v<=r?1:0;default->v>=r?1:0;};}return v;}
  double add(){double v=mul();while(op("+")||op("-")){String o=t.text;next();double r=mul();v=o.equals("+")?v+r:v-r;}return v;}
  double mul(){double v=power();while(op("*")||op("/")||op("%")){String o=t.text;next();double r=power();v=switch(o){case "*"->v*r;case "/"->r==0?0:v/r;default->r==0?0:v%r;};}return v;}
  double power(){double v=unary();if(take("^"))v=Math.pow(v,power());return v;}
  double unary(){if(take("!"))return unary()==0?1:0;if(take("-"))return -unary();if(take("+"))return unary();return primary();}
  double primary(){if(t.type==Type.NUM){double n=t.n;next();return n;}if(t.type==Type.LP){next();double n=conditional();expect(Type.RP);return n;}if(t.type!=Type.ID)throw new IllegalArgumentException("Expected Molang value, got "+t.text);
   String id=t.text.toLowerCase(Locale.ROOT);next();if(id.equals("true"))return 1;if(id.equals("false"))return 0;if(id.equals("math.pi"))return Math.PI;if(id.equals("math.e"))return Math.E;
   if(t.type==Type.LP){next();java.util.List<Double>a=new java.util.ArrayList<>();if(t.type!=Type.RP){a.add(conditional());while(t.type==Type.COMMA){next();a.add(conditional());}}expect(Type.RP);return call(id,a);}return vars.getOrDefault(id,0.0);
  }
  double call(String f,java.util.List<Double>a){double x=a.size()>0?a.get(0):0,y=a.size()>1?a.get(1):0,z=a.size()>2?a.get(2):0;return switch(f){
   case "math.abs"->Math.abs(x);case "math.floor"->Math.floor(x);case "math.ceil"->Math.ceil(x);case "math.round"->Math.floor(x+.5);case "math.trunc"->x<0?Math.ceil(x):Math.floor(x);case "math.frac"->x-Math.floor(x);case "math.sign"->Math.signum(x);case "math.sqrt"->Math.sqrt(Math.max(0,x));case "math.exp"->Math.exp(x);case "math.ln"->x<=0?0:Math.log(x);case "math.log"->x<=0?0:Math.log10(x);case "math.sin"->Math.sin(x);case "math.cos"->Math.cos(x);case "math.tan"->Math.tan(x);case "math.asin"->Math.asin(x);case "math.acos"->Math.acos(x);case "math.atan"->Math.atan(x);case "math.atan2"->Math.atan2(x,y);case "math.min"->Math.min(x,y);case "math.max"->Math.max(x,y);case "math.pow"->Math.pow(x,y);case "math.clamp"->Math.max(y,Math.min(z,x));case "math.mod"->y==0?0:x%y;case "math.lerp"->x+(y-x)*z;case "math.lerprotate"->{double d=((y-x+180)%360+360)%360-180;yield x+d*z;}case "math.hermite_blend"->x*x*(3-2*x);case "math.smoothstep"->{double q=Math.max(0,Math.min(1,(z-x)/(y-x)));yield q*q*(3-2*q);}case "math.random"->x+Math.random()*(y-x);case "math.random_integer"->(int)Math.floor(x+Math.random()*(y-x+1));case "math.die_roll"->{int n=(int)x,sides=(int)y;double sum=0;for(int i=0;i<n;i++)sum+=1+(int)(Math.random()*Math.max(1,sides));yield sum;}default->throw new IllegalArgumentException("Unsupported Molang function: "+f);};}
 }
}
