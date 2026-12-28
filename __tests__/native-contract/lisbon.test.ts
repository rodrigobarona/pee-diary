/** @jest-environment-options {"timezone": "Europe/Lisbon"} */
import { buildZoneContract, expectContractFile, type DeviceSettings } from "./build-contract";

let mockDevice: DeviceSettings = { regionCode: null, uses24hourClock: null, firstWeekday: null };
jest.mock("expo-localization", () => ({
  getLocales: () => [{ languageCode: "en", regionCode: mockDevice?.regionCode ?? null }],
  getCalendars: () => [mockDevice ?? {}],
}));

test("answers as recorded in Europe/Lisbon", () => {
  expect(Intl.DateTimeFormat().resolvedOptions().timeZone).toBe("Europe/Lisbon");
  expectContractFile(
    "cases/lisbon.json",
    buildZoneContract("Europe/Lisbon", (settings) => { mockDevice = settings; })
  );
});
