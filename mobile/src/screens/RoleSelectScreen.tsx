import { Pressable, ScrollView, StyleSheet, Text, View } from "react-native";
import { useSafeAreaInsets } from "react-native-safe-area-context";
import { ROLES, type RoleId } from "../lib/roles";
import { colors } from "../theme";

export function RoleSelectScreen({ onSelect }: { onSelect: (role: RoleId) => void }) {
  const insets = useSafeAreaInsets();
  return (
    <ScrollView
      style={styles.root}
      contentContainerStyle={{ paddingTop: insets.top + 36, paddingBottom: insets.bottom + 32, paddingHorizontal: 20 }}
    >
      <Text style={styles.brand}>필쇼츠</Text>
      <Text style={styles.heading}>지금 어떤 기분{"\n"}이고 싶어요?</Text>
      <Text style={styles.sub}>고른 기분에 맞는 쇼츠만 모아서 보여 드려요.</Text>
      <View style={styles.list}>
        {ROLES.map((role) => (
          <Pressable
            key={role.id}
            accessibilityRole="button"
            accessibilityLabel={`${role.id}, ${role.description}`}
            onPress={() => onSelect(role.id)}
            style={({ pressed }) => [styles.card, pressed && styles.cardPressed]}
          >
            <View style={[styles.bar, { backgroundColor: role.accent }]} />
            <View style={styles.cardText}>
              <Text style={styles.cardTitle}>{role.id}</Text>
              <Text style={styles.cardDesc}>{role.description}</Text>
            </View>
            <Text style={[styles.arrow, { color: role.accent }]}>›</Text>
          </Pressable>
        ))}
      </View>
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  root: { flex: 1, backgroundColor: colors.bg },
  brand: { color: colors.textDim, fontSize: 14, fontWeight: "700", letterSpacing: 2 },
  heading: { color: colors.text, fontSize: 34, fontWeight: "800", lineHeight: 42, marginTop: 12 },
  sub: { color: colors.textDim, fontSize: 15, marginTop: 12 },
  list: { marginTop: 32, gap: 12 },
  card: {
    flexDirection: "row",
    alignItems: "center",
    backgroundColor: colors.surface,
    borderColor: colors.surfaceBorder,
    borderWidth: 1,
    borderRadius: 18,
    paddingVertical: 18,
    paddingRight: 18,
    overflow: "hidden",
  },
  cardPressed: { opacity: 0.75 },
  bar: { width: 5, alignSelf: "stretch", borderRadius: 3, marginRight: 16, marginLeft: 0 },
  cardText: { flex: 1 },
  cardTitle: { color: colors.text, fontSize: 20, fontWeight: "700" },
  cardDesc: { color: colors.textDim, fontSize: 14, marginTop: 4 },
  arrow: { fontSize: 30, fontWeight: "300" },
});
