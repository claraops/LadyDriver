import { useNavigate } from "react-router";
import { MapPin, Clock, Menu, User } from "lucide-react";

export function Home() {
  const navigate = useNavigate();

  const recentPlaces = [
    { name: "Maison", address: "123 Rue de la Paix, Paris", icon: "🏠" },
    { name: "Travail", address: "45 Avenue des Champs-Élysées", icon: "💼" },
    { name: "Gare du Nord", address: "18 Rue de Dunkerque, Paris", icon: "🚉" },
  ];

  return (
    <div className="min-h-screen bg-gray-50 flex flex-col">
      {/* Header */}
      <div className="bg-[#1E88E5] px-6 py-6">
        <div className="flex items-center justify-between mb-6">
          <button className="text-white p-2 -ml-2">
            <Menu className="w-6 h-6" />
          </button>
          <h1 className="text-xl font-semibold text-white">SafeRide</h1>
          <button className="text-white p-2 -mr-2">
            <User className="w-6 h-6" />
          </button>
        </div>

        {/* Search Box */}
        <button
          onClick={() => navigate("/select-destination")}
          className="w-full bg-white rounded-2xl p-4 flex items-center gap-3 shadow-lg"
        >
          <div className="w-10 h-10 bg-[#1E88E5]/10 rounded-full flex items-center justify-center">
            <MapPin className="w-5 h-5 text-[#1E88E5]" />
          </div>
          <div className="text-left flex-1">
            <p className="text-gray-400 text-sm">Où allez-vous ?</p>
          </div>
        </button>
      </div>

      {/* Content */}
      <div className="flex-1 px-6 py-6">
        {/* Recent Places */}
        <div className="mb-6">
          <h2 className="text-lg font-semibold text-gray-900 mb-4">
            Lieux récents
          </h2>
          <div className="space-y-3">
            {recentPlaces.map((place, index) => (
              <button
                key={index}
                onClick={() => navigate("/select-destination")}
                className="w-full bg-white rounded-xl p-4 flex items-center gap-3 shadow-sm hover:shadow-md transition-shadow"
              >
                <div className="text-2xl">{place.icon}</div>
                <div className="flex-1 text-left">
                  <p className="font-medium text-gray-900">{place.name}</p>
                  <p className="text-sm text-gray-500">{place.address}</p>
                </div>
              </button>
            ))}
          </div>
        </div>

        {/* Quick Actions */}
        <div className="grid grid-cols-2 gap-4">
          <button className="bg-white rounded-xl p-4 shadow-sm hover:shadow-md transition-shadow">
            <div className="w-12 h-12 bg-[#1E88E5]/10 rounded-full flex items-center justify-center mx-auto mb-3">
              <Clock className="w-6 h-6 text-[#1E88E5]" />
            </div>
            <p className="font-medium text-gray-900 text-sm">Planifier</p>
            <p className="text-xs text-gray-500 mt-1">Plus tard</p>
          </button>

          <button className="bg-white rounded-xl p-4 shadow-sm hover:shadow-md transition-shadow">
            <div className="w-12 h-12 bg-[#1E88E5]/10 rounded-full flex items-center justify-center mx-auto mb-3">
              <MapPin className="w-6 h-6 text-[#1E88E5]" />
            </div>
            <p className="font-medium text-gray-900 text-sm">Ajouter</p>
            <p className="text-xs text-gray-500 mt-1">Un favori</p>
          </button>
        </div>
      </div>
    </div>
  );
}
