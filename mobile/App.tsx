import { StatusBar } from "expo-status-bar";
import { useCallback, useState } from "react";
import { SafeAreaProvider } from "react-native-safe-area-context";
import type { RoleId } from "./src/lib/roles";
import { FeedScreen } from "./src/screens/FeedScreen";
import { RoleSelectScreen } from "./src/screens/RoleSelectScreen";

export default function App() {
  const [role, setRole] = useState<RoleId | null>(null);
  const back = useCallback(() => setRole(null), []);
  return (
    <SafeAreaProvider>
      <StatusBar style="light" />
      {role ? <FeedScreen role={role} onBack={back} /> : <RoleSelectScreen onSelect={setRole} />}
    </SafeAreaProvider>
  );
}
