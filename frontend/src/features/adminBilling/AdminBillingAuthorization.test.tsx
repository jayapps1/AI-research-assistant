import { describe, expect, it, vi } from "vitest";
import { render, screen } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { SystemAdminBillingRoute } from "../../auth/guards";
const auth = vi.hoisted(() => ({ hasCapability: vi.fn() }));
vi.mock("../../auth/AuthProvider", () => ({ useAuth: () => auth }));
describe("Commercial admin UI authorization", () => {
  it.each(["USER", "ADMIN", "WORKSPACE_ADMIN", "ICT_ADMIN", "SYSTEM_ADMIN"])(
    "requires canonical role for %s",
    (role) => {
      auth.hasCapability.mockImplementation(
        (capability) =>
          capability === "SYSTEM_ADMIN" && role === "SYSTEM_ADMIN",
      );
      render(
        <MemoryRouter initialEntries={["/admin/billing"]}>
          <Routes>
            <Route element={<SystemAdminBillingRoute />}>
              <Route
                path="/admin/billing"
                element={<h1>Commercial admin allowed</h1>}
              />
            </Route>
          </Routes>
        </MemoryRouter>,
      );
      if (role === "SYSTEM_ADMIN")
        expect(
          screen.getByText("Commercial admin allowed"),
        ).toBeInTheDocument();
      else
        expect(
          screen.queryByText("Commercial admin allowed"),
        ).not.toBeInTheDocument();
    },
  );
});
