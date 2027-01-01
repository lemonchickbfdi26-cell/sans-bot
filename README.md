# Санс Бот

Уворачивается за тебя от атак в DELTATRAVELER на телефоне (бой с Сансом из GG!Underfell). Меню боя выбираешь ты сам.

1. Собери APK: вкладка Actions → Build APK. Готовый файл появится в Releases → latest.
2. Установи, открой «Санс Бот», включи его в специальных возможностях и разреши запись всего экрана.
3. Открой игру, слева нажми ▶. Во время атаки не касайся экрана.

Проверка на компьютере без телефона (мини-симулятор боя):

    javac -encoding UTF-8 -d out app/src/main/java/com/leon/sansbot/{Frame,Comp,Scene,Vision,Tracker,Physics,JumpFit,Lessons,Memory,Maps,Route,Runner,Planner,Brain}.java test/com/leon/sansbot/Sim.java
    java -cp out:app/src/main/resources com.leon.sansbot.Sim 6

Бой с Хлебом (`Bread.java`) проверяется отдельным симулятором: нужна папка с картинками `crumb*.png`, `grain*.png` и `loaf.png`.

    javac -encoding UTF-8 -d out app/src/main/java/com/leon/sansbot/{Frame,Bread}.java test/com/leon/sansbot/BreadSim.java
    java -cp out com.leon.sansbot.BreadSim папка 40

Таблицы для атак с платформами (`route0.gz`, `route1.gz`) пересчитываются так: добавь к списку файлов `test/com/leon/sansbot/Solve.java` и запусти `java -cp out com.leon.sansbot.Solve 0 0.05`, потом то же с `1`.
