import React from "react";
import { StatusBar } from "expo-status-bar";
import { SafeAreaView, StyleSheet } from "react-native";
import RouteMap from "./src/components/RouteMap";
import type { RouteLeg } from "./src/types/route";

// Rota de exemplo fixa (Entrecampos -> Marquês de Pombal) só para testar o componente.
const DEMO_LEGS: RouteLeg[] = [
  {
    mode: "METRO",
    line: "Linha Amarela",
    fromStop: "Entrecampos",
    toStop: "Marquês de Pombal",
    departureTime: "14:12",
    arrivalTime: "14:20",
    path: [
      { lat: 38.7444, lng: -9.1394 },
      { lat: 38.738, lng: -9.144 },
      { lat: 38.7255, lng: -9.15 },
    ],
  },
];

export default function App() {
  return (
    <SafeAreaView style={styles.container}>
      <StatusBar style="auto" />
      <RouteMap legs={DEMO_LEGS} />
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  container: { flex: 1 },
});
