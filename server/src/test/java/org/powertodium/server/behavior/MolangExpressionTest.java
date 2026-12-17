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
    @Test void rejectsUnsupportedSyntax(){
        assertThrows(IllegalArgumentException.class,()->MolangExpression.evaluate("query.health + @",Map.of()));
    }
}
