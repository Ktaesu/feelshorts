import { Pressable, StyleSheet, Text } from "react-native";
import { colors } from "../theme";

export function Button({ label, onPress, accent }: { label: string; onPress: () => void; accent?: string }) {
  return (
    <Pressable
      accessibilityRole="button"
      onPress={onPress}
      style={({ pressed }) => [styles.btn, { backgroundColor: accent ?? colors.text }, pressed && styles.pressed]}
    >
      <Text style={styles.label}>{label}</Text>
    </Pressable>
  );
}

const styles = StyleSheet.create({
  btn: { paddingHorizontal: 24, paddingVertical: 13, borderRadius: 999, minWidth: 140, alignItems: "center" },
  pressed: { opacity: 0.8 },
  label: { color: colors.bg, fontSize: 16, fontWeight: "700" },
});
