package pl.robrun;

enum Role {
    CIVILIAN("Cywil", "<white>", "civ"), CRIMINAL("Przestępca", "<red>", "crim"),
    POLICE("Policjant", "<blue>", "cop"), OUTLAW("Banita", "<gold>", "out");
    final String label, color, team;
    Role(String label, String color, String team) { this.label = label; this.color = color; this.team = team; }
}
