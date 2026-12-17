package org.powertodium.server.behavior;

import org.junit.jupiter.api.Test;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class MolangExpressionTest {
    @Test void evaluatesArithmeticVariablesAndFunctions(){
        assertEquals(7.0,MolangExpression.evaluate("query.health / 2 + math.max(1, 3)",Map.of("query.health",8.0)),0.0001);
    }
    @Test void evaluatesBooleanAndTernaryExpressions(){
        assertTrue(MolangExpression.test("query.health > 5 && property.is_angry == 1 ? 1 : 0",Map.of("query.health",8.0,"property.is_angry",1.0)));
        assertFalse(MolangExpression.test("query.health < 5 || 0",Map.of("query.health",8.0)));
    }
    @Test void evaluatesExpandedMolangMathFunctions(){
        assertEquals(8.0,MolangExpression.evaluate("math.pow(2, 3)",Map.of()),0.0001);
        assertEquals(0.5,MolangExpression.evaluate("math.lerp(0, 1, 0.5)",Map.of()),0.0001);
        assertEquals(1.0,MolangExpression.evaluate("math.hermite_blend(0.5)",Map.of()),0.0001);
        assertEquals(3.0,MolangExpression.evaluate("2 ^ 3 % 5",Map.of()),0.0001);
        assertEquals(Math.PI,MolangExpression.evaluate("math.pi",Map.of()),0.0001);
    }
    @Test void rejectsUnsupportedSyntax(){
        assertThrows(IllegalArgumentException.class,()->MolangExpression.evaluate("query.health + @",Map.of()));
    }
}
