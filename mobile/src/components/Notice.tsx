import type { ReactNode } from "react";
import { StyleSheet, Text, View } from "react-native";
import { colors } from "../theme";

export function Notice({ title, body, children }: { title: string; body?: string; children?: ReactNode }) {
  return (
    <View style={styles.box} accessibilityRole="alert">
      <Text style={styles.title}>{title}</Text>
      {body ? <Text style={styles.body}>{body}</Text> : null}
      {children ? <View style={styles.actions}>{children}</View> : null}
    </View>
  );
}

const styles = StyleSheet.create({
  box: { flex: 1, alignItems: "center", justifyContent: "center", paddingHorizontal: 32, backgroundColor: colors.bg },
  title: { color: colors.text, fontSize: 20, fontWeight: "700", textAlign: "center" },
  body: { color: colors.textDim, fontSize: 15, lineHeight: 22, marginTop: 10, textAlign: "center" },
  actions: { marginTop: 24, gap: 12, alignItems: "center" },
});
