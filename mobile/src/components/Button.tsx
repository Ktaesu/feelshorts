import { Pressable, StyleSheet, Text } from "react-native";
import { colors } from "../theme";

interface Props {
  label: string;
  onPress: () => void;
  /** 배경색 (기본: 밝은 글자색) */
  accent?: string;
  /** 글자색 (기본: 어두운 배경색 — 밝은 배경용). 어두운 accent 에는 밝은 색을 넘긴다. */
  labelColor?: string;
}

export function Button({ label, onPress, accent, labelColor }: Props) {
  return (
    <Pressable
      accessibilityRole="button"
      onPress={onPress}
      style={({ pressed }) => [styles.btn, { backgroundColor: accent ?? colors.text }, pressed && styles.pressed]}
    >
      <Text style={[styles.label, labelColor ? { color: labelColor } : null]}>{label}</Text>
    </Pressable>
  );
}

const styles = StyleSheet.create({
  btn: { paddingHorizontal: 24, paddingVertical: 13, borderRadius: 999, minWidth: 140, alignItems: "center" },
  pressed: { opacity: 0.8 },
  label: { color: colors.bg, fontSize: 16, fontWeight: "700" },
});
