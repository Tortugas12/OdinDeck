using System.Windows;
using System.Windows.Controls;

namespace OdinDeckPlayniteBridge
{
    public partial class SettingsView : UserControl
    {
        private readonly BridgeSettingsViewModel viewModel;

        public SettingsView(BridgeSettingsViewModel viewModel)
        {
            InitializeComponent();
            this.viewModel = viewModel;
            DataContext = viewModel;
        }

        private void OnRegenerateTokenClick(object sender, RoutedEventArgs e)
        {
            viewModel.Settings.SharedLanToken = BridgeSettings.GenerateToken();
        }
    }
}
