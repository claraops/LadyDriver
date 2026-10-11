import { createBrowserRouter } from "react-router";
import { Onboarding } from "./pages/Onboarding";
import { Signup } from "./pages/Signup";
import { Login } from "./pages/Login";
import { Home } from "./pages/Home";
import { SelectDestination } from "./pages/SelectDestination";
import { SearchingDriver } from "./pages/SearchingDriver";
import { DriverInfo } from "./pages/DriverInfo";
import { RideInProgress } from "./pages/RideInProgress";
import { Rating } from "./pages/Rating";

export const router = createBrowserRouter([
  {
    path: "/",
    Component: Onboarding,
  },
  {
    path: "/signup",
    Component: Signup,
  },
  {
    path: "/login",
    Component: Login,
  },
  {
    path: "/home",
    Component: Home,
  },
  {
    path: "/select-destination",
    Component: SelectDestination,
  },
  {
    path: "/searching",
    Component: SearchingDriver,
  },
  {
    path: "/driver-info",
    Component: DriverInfo,
  },
  {
    path: "/ride",
    Component: RideInProgress,
  },
  {
    path: "/rating",
    Component: Rating,
  },
]);
