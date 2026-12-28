/** @jest-environment-options {"timezone": "Atlantic/Azores"} */
import { buildZoneContract, expectContractFile, type DeviceSettings } from "./build-contract";

let mockDevice: DeviceSettings = { regionCode: null, uses24hourClock: null, firstWeekday: null };
jest.mock("expo-localization", () => ({
  getLocales: () => [{ languageCode: "en", regionCode: mockDevice?.regionCode ?? null }],
  getCalendars: () => [mockDevice ?? {}],
}));

test("answers as recorded in Atlantic/Azores", () => {
  expect(Intl.DateTimeFormat().resolvedOptions().timeZone).toBe("Atlantic/Azores");
  expectContractFile(
    "cases/azores.json",
    buildZoneContract("Atlantic/Azores", (settings) => { mockDevice = settings; })
  );
});
