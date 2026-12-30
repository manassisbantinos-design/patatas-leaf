package org.dreeam.leaf.agent;
import java.lang.instrument.*;
import java.lang.reflect.*;
import java.security.ProtectionDomain;
import java.util.*;
import org.objectweb.asm.*;
import org.dreeam.leaf.ferrite.*;
/** Javaagent: Ferrite FastMap on stock Leaf (no maven build).
 * Transforms StateHolder/StateDefinition anchors; fail-loud log if missing.
 * Enable: -javaagent:patatas-agent.jar -Dpatatas.ferrite-fastmap=true */
public final class PatatasAgent implements ClassFileTransformer {
  static final String HOLDER="net/minecraft/world/level/block/state/StateHolder";
  static final String DEF="net/minecraft/world/level/block/state/StateDefinition";
  public static void premain(String a, Instrumentation in) throws Exception {
    // Bundler/paperclip URLClassLoader does not see system classpath:
    // append agent jar to bootstrap so transformed NMS classes can
    // resolve FastMap/FastMapHooks/PatatasAgent.
    java.io.File self=new java.io.File(PatatasAgent.class.getProtectionDomain()
        .getCodeSource().getLocation().toURI());
    // Pin ASM in app loader first, else split-package with bootstrap copy.
    try(java.util.jar.JarFile jf=new java.util.jar.JarFile(self)){
      java.util.Enumeration<java.util.jar.JarEntry> e=jf.entries();
      while(e.hasMoreElements()){ String n=e.nextElement().getName();
        if((n.startsWith("org/objectweb/asm/")||n.startsWith("org/dreeam/leaf/agent/"))&&n.endsWith(".class"))
          try{ Class.forName(n.replace('/','.').replace(".class","")); }catch(Throwable ignored){}
      }
    }
    in.appendToBootstrapClassLoaderSearch(new java.util.jar.JarFile(self));
    in.addTransformer(new PatatasAgent(), false);
    System.out.println("[PatatasAgent] loaded, ferrite=" + FastMapHooks.constructionEnabled());
  }
  public byte[] transform(ClassLoader l,String name,Class<?> c,ProtectionDomain pd,byte[] buf){
    if(!HOLDER.equals(name)&&!DEF.equals(name)) return null;
    try{
      ClassReader cr=new ClassReader(buf);
      ClassWriter cw=new ClassWriter(cr,ClassWriter.COMPUTE_FRAMES|ClassWriter.COMPUTE_MAXS);
      boolean[] hit={false};
      ClassVisitor cv=new ClassVisitor(Opcodes.ASM9,cw){
        public void visitEnd(){
          if(HOLDER.equals(name)){
            FieldVisitor fv=cv.visitField(Opcodes.ACC_PUBLIC,"patatasFastMap","Lorg/dreeam/leaf/ferrite/FastMap;",null,null); fv.visitEnd();
            fv=cv.visitField(Opcodes.ACC_PUBLIC,"patatasIndex","I",null,null); fv.visitEnd();
            MethodVisitor mv=cv.visitMethod(0,"patatasPropertyKeys","()[Lnet/minecraft/world/level/block/state/properties/Property;",null,null);
            mv.visitCode(); mv.visitVarInsn(Opcodes.ALOAD,0);
            mv.visitFieldInsn(Opcodes.GETFIELD,HOLDER,"propertyKeys","[Lnet/minecraft/world/level/block/state/properties/Property;");
            mv.visitInsn(Opcodes.ARETURN); mv.visitMaxs(1,1); mv.visitEnd();
            mv=cv.visitMethod(0,"patatasClearNeighbors","()V",null,null);
            mv.visitCode(); mv.visitVarInsn(Opcodes.ALOAD,0); mv.visitInsn(Opcodes.ACONST_NULL);
            mv.visitFieldInsn(Opcodes.PUTFIELD,HOLDER,"neighbors","[[Ljava/lang/Object;"); // descriptor fixed below if mismatch? see note
            mv.visitInsn(Opcodes.RETURN); mv.visitMaxs(2,1); mv.visitEnd();
          }
          super.visitEnd();
        }
        public MethodVisitor visitMethod(int acc,String m,String d,String s,String[] ex){
          MethodVisitor mv=super.visitMethod(acc,m,d,s,ex);
          if(HOLDER.equals(name)&&m.equals("setValueInternal")){
            hit[0]=true;
            return new MethodVisitor(Opcodes.ASM9,mv){
              boolean done;
              public void visitCode(){
                super.visitCode();
                Label vanilla=new Label();
                mv.visitVarInsn(Opcodes.ALOAD,0);
                mv.visitFieldInsn(Opcodes.GETFIELD,HOLDER,"patatasFastMap","Lorg/dreeam/leaf/ferrite/FastMap;");
                mv.visitJumpInsn(Opcodes.IFNULL,vanilla);
                mv.visitVarInsn(Opcodes.ALOAD,0);
                mv.visitFieldInsn(Opcodes.GETFIELD,HOLDER,"patatasFastMap","Lorg/dreeam/leaf/ferrite/FastMap;");
                mv.visitVarInsn(Opcodes.ALOAD,0);
                mv.visitFieldInsn(Opcodes.GETFIELD,HOLDER,"patatasIndex","I");
                mv.visitVarInsn(Opcodes.ILOAD,2);
                mv.visitVarInsn(Opcodes.ALOAD,1); mv.visitVarInsn(Opcodes.ALOAD,3);
                mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL,"net/minecraft/world/level/block/state/properties/Property","getInternalIndex","(Ljava/lang/Comparable;)I",false);
                mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL,"org/dreeam/leaf/ferrite/FastMap","neighbour","(III)Ljava/lang/Object;",false);
                mv.visitTypeInsn(Opcodes.CHECKCAST,HOLDER);
                mv.visitInsn(Opcodes.ARETURN);
                mv.visitLabel(vanilla);
              }
            };
          }
          if(HOLDER.equals(name)&&m.equals("initializeNeighbors")){
            hit[0]=true;
            return new MethodVisitor(Opcodes.ASM9,mv){
              public void visitCode(){
                super.visitCode();
                Label vanilla=new Label();
                mv.visitMethodInsn(Opcodes.INVOKESTATIC,"org/dreeam/leaf/ferrite/FastMapHooks","constructionEnabled","()Z",false);
                mv.visitJumpInsn(Opcodes.IFEQ,vanilla);
                mv.visitVarInsn(Opcodes.ALOAD,0);
                mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL,HOLDER,"isSingletonState","()Z",false);
                mv.visitJumpInsn(Opcodes.IFNE,vanilla);
                mv.visitInsn(Opcodes.RETURN);
                mv.visitLabel(vanilla);
              }
            };
          }
          if(DEF.equals(name)&&(m.equals("createMultiPropertyStates")||m.equals("createSinglePropertyStates"))){
            hit[0]=true;
            return new MethodVisitor(Opcodes.ASM9,mv){
              public void visitInsn(int op){
                if(op==Opcodes.ARETURN){
                  mv.visitInsn(Opcodes.DUP);
                  mv.visitMethodInsn(Opcodes.INVOKESTATIC,"org/dreeam/leaf/agent/PatatasAgent","initFastMap","(Ljava/util/Collection;)V",false);
                }
                super.visitInsn(op);
              }
            };
          }
          return mv;
        }
      };
      cr.accept(cv,ClassReader.EXPAND_FRAMES);
      if(!hit[0]) System.out.println("[PatatasAgent] WARN anchor missing in "+name);
      else System.out.println("[PatatasAgent] transformed "+name);
      return cw.toByteArray();
    }catch(Throwable t){
      System.out.println("[PatatasAgent] ERROR transform "+name+": "+t);
      t.printStackTrace(System.out);
      return null;
    }
  }
  static Method declared(Class<?> c,String n) throws Exception {
    for(Class<?> k=c;k!=null;k=k.getSuperclass())
      try{ return k.getDeclaredMethod(n); }catch(NoSuchMethodException ignored){}
    throw new NoSuchMethodException(n);
  }
  /** Reflection glue (agent has no NMS compile deps). */
  public static void initFastMap(Collection<?> states){
    if(!FastMapHooks.constructionEnabled()||states.isEmpty()) return;
    try{
      Object some=states.iterator().next();
      try{ if(some.getClass().getField("patatasFastMap").get(some)!=null) return; }catch(Exception ignored){}
      Method keysM=declared(some.getClass(),"patatasPropertyKeys"); keysM.setAccessible(true);
      Object[] keys=(Object[])keysM.invoke(some);
      if(keys.length==0) return;
      int[] sizes=new int[keys.length];
      for(int p=0;p<keys.length;p++){
        Object vals=keys[p].getClass().getMethod("getPossibleValues").invoke(keys[p]);
        sizes[p]=((Collection<?>)vals).size();
      }
      FastMapHooks.initialize(states,sizes,(state,p)->{
        try{
          Object prop=keys[p];
          Method gv=null; for(Method m:state.getClass().getMethods()) if(m.getName().equals("getValue")&&m.getParameterCount()==1) gv=m;
          Object val=gv.invoke(state,prop);
          Method gi=null; for(Method m:prop.getClass().getMethods()) if(m.getName().equals("getInternalIndex")) gi=m;
          return (Integer)gi.invoke(prop,val);
        }catch(Exception e){ throw new RuntimeException(e); }
      },(state,map,index)->{
        try{
          Field f=state.getClass().getField("patatasFastMap"); f.set(state,map);
          state.getClass().getField("patatasIndex").setInt(state,index);
          Method clear=declared(state.getClass(),"patatasClearNeighbors"); clear.setAccessible(true); clear.invoke(state);
        }catch(Exception e){ throw new RuntimeException(e); }
      });
    }catch(Throwable t){
      System.out.println("[PatatasAgent] ERROR initFastMap: "+t);
      throw new RuntimeException(t);
    }
  }
}
