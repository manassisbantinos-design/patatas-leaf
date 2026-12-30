# Patatas javaagent (stock Leaf, no maven build)
Ferrite FastMap via bytecode transform of StateHolder/StateDefinition.
Build: ./build.sh (ASM from Maven Central, shaded)
Use: java -javaagent:patatas-agent.jar -Dpatatas.ferrite-fastmap=true -jar leaf.jar nogui
Engagement proof: log "[PatatasLeaf] Ferrite FastMap engaged".
Flag off = vanilla neighbours. Anchors verified Leaf 26.3 / vanilla 26.3.
