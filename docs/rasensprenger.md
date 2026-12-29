# Rasensprenger und Brandschutz

## Einen Kanal einrichten

1. Platziere den Wasserverteiler **Water Supply** Ã¼ber einem Rohr, das Forge-Wasser von unten einspeist. Oben auf dem Rohr muss Platz fÃ¼r den Verteiler sein.
2. Ã–ffne den Verteiler, trage beispielsweise `Garten` als Kanal ein und bestÃ¤tige mit **Apply** oder der Eingabetaste. Ein leerer Kanal verteilt kein Wasser.
3. Platziere einen Gartenregner auf Gras oder einen Feuersprinkler unter einem massiven Deckenblock. Neu platzierte GerÃ¤te Ã¼bernehmen den zuletzt bestÃ¤tigten Kanal deines Spielers wÃ¤hrend der Sitzung. Du kannst ihn im GerÃ¤t Ã¤ndern.
4. Lass beide seitlichen SignaleingÃ¤nge frei, wenn der Verteiler immer laufen soll. Bei angeschlossenem Signalkabel Ã¶ffnet ein aktives Signal links oder rechts den Verteiler. Mit zwei inaktiven EingÃ¤ngen bleibt er geschlossen.

Alle geladenen GerÃ¤te mit identischem Kanalnamen in derselben Dimension teilen sich die Versorgung. FÃ¼r unabhÃ¤ngige Bereiche verwende unterschiedliche Namen. Weitere Verteiler auf demselben Kanal erhÃ¶hen das Wasserangebot.

## BewÃ¤sserungsflÃ¤che einstellen

| GerÃ¤t | Bedienung |
| --- | --- |
| Pop-up Sprinkler | Der Versenkregner besprÃ¼ht den gesamten blauen Sektor gleichzeitig. Mit + und âˆ’ lÃ¤sst sich die Wurfweite von 1 bis 12 BlÃ¶cken einstellen. |
| Impact Sprinkler | Der Schlagregner schwenkt schrittweise bis zum Ende des Sektors und lÃ¤uft schnell zurÃ¼ck. Bei 360Â° dreht er durchgehend in einer Richtung. Seine Wurfweite betrÃ¤gt 1 bis 24 BlÃ¶cke. |
| Oscillating Sprinkler | Beim Viereckregner zieht jeder Griff eine Seite der FlÃ¤che unabhÃ¤ngig bis zu 16 BlÃ¶cke vom GerÃ¤t weg. Oben ist Norden. |
| Fire Sprinkler | Der Deckensprinkler beregnet den Bereich darunter, sobald Wasser flieÃŸt. Er verbraucht auch ohne Feuer Wasser. |

Beim Kreisrad liegt die Blickrichtung beim Ã–ffnen oben. Der Buchstabe N markiert Norden. Ziehe den inneren Griff an den Anfang und den Ã¤uÃŸeren an das Ende des Sektors. Die blaue FlÃ¤che verlÃ¤uft im Uhrzeigersinn. Zeigen beide Griffe in dieselbe Richtung, entsteht ein Vollkreis. FÃ¼r eine Gartenecke ziehe die Griffe auf die beiden GrundstÃ¼cksgrenzen und prÃ¼fe, ob die 90Â°-FlÃ¤che nach innen zeigt.

Beim SchlieÃŸen mit Escape werden die Ã„nderungen verworfen. BestÃ¤tige mit **Apply** oder der Eingabetaste.

## Wasserverbrauch in mB/t

Die Anzeige zeigt die zugeteilte Wassermenge und den Bedarf bei voller Versorgung. Der Verteiler puffert bis zu 1.000 mB und verteilt alle fÃ¼nf Spielticks Wasser. Nach dem Abschalten der Pumpe kann daher noch Wasser aus dem Puffer flieÃŸen.

Die Gartenregner benÃ¶tigen je acht QuadratblÃ¶cke eingestellter FlÃ¤che 1 mB/t, aufgerundet auf ganze mB/t. Der Feuersprinkler benÃ¶tigt 8 mB/t. Ein Viertelkreis mit sechs BlÃ¶cken Radius benÃ¶tigt 4 mB/t und ein Vollkreis bei gleicher Wurfweite 15 mB/t.

BenÃ¶tigen zwei Regner zusammen 20 mB/t und liefern die Verteiler nach dem Leeren des Puffers nur 10 mB/t, erhÃ¤lt jeder die HÃ¤lfte seines jeweiligen Bedarfs. Die Tropfendichte sinkt und die eingestellte Reichweite bleibt erhalten. Bei 0 mB/t stoppt die BewÃ¤sserung und der Versenkregner fÃ¤hrt ein.

Wasser wirkt entlang der sichtbaren Flugbahn. Gartenregner befeuchten Ackerboden und lÃ¶schen Feuer sowie brennende Spieler und Tiere. Niedrige Hindernisse kÃ¶nnen Ã¼bersprÃ¼ht werden. Massive WÃ¤nde und Decken halten die Tropfen auf.
