# Санс Бот

Уворачивается за тебя от атак в DELTATRAVELER на телефоне (бой с Сансом из GG!Underfell). Меню боя выбираешь ты сам.

1. Собери APK: вкладка Actions → Build APK. Готовый файл появится в Releases → latest.
2. Установи, открой «Санс Бот», включи его в специальных возможностях и разреши запись всего экрана.
3. Открой игру, слева нажми ▶. Во время атаки не касайся экрана.

Проверка на компьютере без телефона (мини-симулятор боя):

    javac -encoding UTF-8 -d out app/src/main/java/com/leon/sansbot/{Frame,Comp,Scene,Vision,Tracker,Physics,JumpFit,Lessons,Memory,Planner,Brain}.java test/com/leon/sansbot/Sim.java
    java -cp out com.leon.sansbot.Sim 6
