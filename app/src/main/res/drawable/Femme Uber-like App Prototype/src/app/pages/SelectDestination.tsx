import { useState } from "react";
import { useNavigate } from "react-router";
import { ArrowLeft, MapPin, Navigation, Search } from "lucide-react";

export function SelectDestination() {
  const navigate = useNavigate();
  const [pickup, setPickup] = useState("Ma position actuelle");
  const [destination, setDestination] = useState("");

  const suggestions = [
    { name: "Tour Eiffel", address: "Champ de Mars, Paris", distance: "2.3 km" },
    { name: "Louvre Museum", address: "Rue de Rivoli, Paris", distance: "3.1 km" },
    { name: "Arc de Triomphe", address: "Place Charles de Gaulle, Paris", distance: "4.5 km" },
    { name: "Notre-Dame", address: "Parvis Notre-Dame, Paris", distance: "1.8 km" },
  ];

  const handleConfirm = () => {
    if (destination) {
      navigate("/searching");
    }
  };

  return (
    <div className="min-h-screen bg-gray-50 flex flex-col">
      {/* Header */}
      <div className="bg-white px-6 py-4 flex items-center shadow-sm">
        <button
          onClick={() => navigate("/home")}
          className="text-gray-900 p-2 -ml-2"
        >
          <ArrowLeft className="w-6 h-6" />
        </button>
        <h1 className="text-lg font-semibold text-gray-900 ml-4">
          Planifier votre trajet
        </h1>
      </div>

      {/* Location Inputs */}
      <div className="bg-white px-6 py-6 shadow-sm">
        <div className="space-y-4">
          {/* Pickup */}
          <div className="flex items-center gap-3">
            <div className="flex flex-col items-center">
              <div className="w-3 h-3 bg-[#1E88E5] rounded-full"></div>
              <div className="w-0.5 h-8 bg-gray-300"></div>
            </div>
            <div className="flex-1 relative">
              <Navigation className="absolute left-4 top-1/2 -translate-y-1/2 w-5 h-5 text-[#1E88E5]" />
              <input
                type="text"
                value={pickup}
                onChange={(e) => setPickup(e.target.value)}
                className="w-full pl-12 pr-4 py-3 bg-gray-50 border border-gray-200 rounded-xl focus:outline-none focus:ring-2 focus:ring-[#1E88E5] focus:border-transparent"
                placeholder="Point de départ"
              />
            </div>
          </div>

          {/* Destination */}
          <div className="flex items-center gap-3">
            <div className="w-3 h-3 bg-red-500 rounded-full ml-0"></div>
            <div className="flex-1 relative">
              <MapPin className="absolute left-4 top-1/2 -translate-y-1/2 w-5 h-5 text-red-500" />
              <input
                type="text"
                value={destination}
                onChange={(e) => setDestination(e.target.value)}
                className="w-full pl-12 pr-4 py-3 bg-gray-50 border border-gray-200 rounded-xl focus:outline-none focus:ring-2 focus:ring-[#1E88E5] focus:border-transparent"
                placeholder="Où allez-vous ?"
                autoFocus
              />
            </div>
          </div>
        </div>
      </div>

      {/* Suggestions */}
      <div className="flex-1 px-6 py-6">
        <div className="flex items-center gap-2 mb-4">
          <Search className="w-5 h-5 text-gray-400" />
          <h2 className="text-sm font-medium text-gray-600">
            Suggestions
          </h2>
        </div>

        <div className="space-y-3">
          {suggestions.map((place, index) => (
            <button
              key={index}
              onClick={() => setDestination(place.name)}
              className="w-full bg-white rounded-xl p-4 flex items-start gap-3 shadow-sm hover:shadow-md transition-shadow text-left"
            >
              <div className="w-10 h-10 bg-gray-100 rounded-full flex items-center justify-center flex-shrink-0">
                <MapPin className="w-5 h-5 text-gray-600" />
              </div>
              <div className="flex-1 min-w-0">
                <p className="font-medium text-gray-900">{place.name}</p>
                <p className="text-sm text-gray-500 truncate">{place.address}</p>
              </div>
              <span className="text-sm text-gray-400 flex-shrink-0">
                {place.distance}
              </span>
            </button>
          ))}
        </div>
      </div>

      {/* Confirm Button */}
      {destination && (
        <div className="px-6 pb-6 bg-white shadow-lg">
          <button
            onClick={handleConfirm}
            className="w-full bg-[#1E88E5] text-white py-4 rounded-full font-semibold text-lg shadow-lg hover:bg-[#1565C0] transition-colors"
          >
            Confirmer la destination
          </button>
        </div>
      )}
    </div>
  );
}
