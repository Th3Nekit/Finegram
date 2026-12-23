/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.plugins;

import org.mvel2.MVEL;
import org.mvel2.optimizers.OptimizerFactory;

import java.io.Serializable;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

public final class FGMvel {

    private static volatile boolean ready;
    private static final Map<String, Serializable> compiled = new LinkedHashMap<String, Serializable>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Serializable> eldest) {
            return size() > 64;
        }
    };

    private FGMvel() {
    }

    public static void init() {
        if (ready) return;
        synchronized (FGMvel.class) {
            if (ready) return;
            OptimizerFactory.setDefaultOptimizer(OptimizerFactory.SAFE_REFLECTIVE);
            ready = true;
        }
    }

    public static Object execute(String script, Map<String, Object> variables) {
        init();
        Serializable expression;
        synchronized (compiled) {
            expression = compiled.get(script);
        }
        if (expression == null) {
            expression = MVEL.compileExpression(script);
            synchronized (compiled) {
                compiled.put(script, expression);
            }
        }
        return MVEL.executeExpression(expression, variables != null ? variables : new HashMap<String, Object>());
    }
}
