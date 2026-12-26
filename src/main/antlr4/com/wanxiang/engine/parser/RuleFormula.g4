grammar RuleFormula;

formula : expr EOF ;

expr : orExpr ;

orExpr : andExpr (OR andExpr)* ;

andExpr : comparison (AND comparison)* ;

comparison : additive (COMP_OP additive)? ;

additive : multiplicative ((PLUS | MINUS) multiplicative)* ;

multiplicative : unary ((STAR | SLASH) unary)* ;

unary : (MINUS | BANG) unary | primary ;

primary
    : LPAREN expr RPAREN
    | ALL LPAREN exprList? RPAREN
    | ANY LPAREN exprList? RPAREN
    | NOT LPAREN expr RPAREN
    | IDENT LPAREN exprList? RPAREN
    | IDENT (DOT IDENT)*
    | DICE
    | NUMBER
    | STRING
    | BOOL
    ;

exprList : expr (COMMA expr)* ;

LPAREN : '(' ;
RPAREN : ')' ;
COMMA : ',' ;
DOT : '.' ;
OR : '||' ;
AND : '&&' ;
PLUS : '+' ;
MINUS : '-' ;
STAR : '*' ;
SLASH : '/' ;
BANG : '!' ;
COMP_OP : '>=' | '<=' | '==' | '!=' | '>' | '<' ;
ALL : 'all' ;
ANY : 'any' ;
NOT : 'not' ;
DICE : [0-9]+ [dD] [0-9]+ ;
NUMBER : [0-9]+ ('.' [0-9]+)? ;
STRING : '"' (ESC | ~["\\])* '"' ;
fragment ESC : '\\' . ;
BOOL : 'true' | 'false' ;
IDENT : [a-zA-Z_] [a-zA-Z0-9_]* ;
WS : [ \t\r\n]+ -> skip ;
